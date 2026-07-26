package pl.bartosz.rynekhelper.scan;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import pl.bartosz.rynekhelper.data.MarketListing;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Odpowiada za dwie rzeczy, obie sterowane tickiem (bo czekamy na odpowiedź serwera,
 * a nie wolno blokować wątku klienta):
 * <p>
 * 1) Pełne skanowanie - otwiera /rynek, czyta stronę, klika "następna strona",
 * czeka aż zawartość faktycznie się zmieni, powtarza.
 * <p>
 * 2) Nawigacja do konkretnej oferty przy zakupie - dochodzi do właściwej strony,
 * PONOWNIE parsuje slot i weryfikuje że to wciąż ta sama oferta (ktoś mógł ją
 * kupić w międzyczasie), i dopiero wtedy klika.
 * <p>
 * Rozpoznawanie przycisku "następna strona" działa przez treść lore, a nie
 * sztywny numer slotu - jeśli układ GUI się kiedyś zmieni, to i tak zadziała.
 */
public final class MarketScanner {

    public static final MarketScanner INSTANCE = new MarketScanner();

    private static final int MAX_PAGES = 60;
    private static final int OPEN_TIMEOUT_TICKS = 100;        // ~5s na otwarcie GUI po komendzie
    private static final int PAGE_CHANGE_TIMEOUT_TICKS = 60;   // ~3s na zmianę zawartości po kliknięciu strony

    public record ScanProgress(int currentPage, int foundSoFar) {
    }

    private enum State {IDLE, WAITING_FOR_OPEN, READING_PAGE, WAITING_FOR_PAGE_CHANGE, NAVIGATING, DONE}

    private enum Op {NONE, SCAN, PURCHASE}

    private State state = State.IDLE;
    private Op op = Op.NONE;
    private int ticksWaited = 0;
    private int currentPage = 0;
    private String lastSignature = null;

    private final List<MarketListing> cache = new ArrayList<>();

    private Consumer<ScanProgress> onProgress;
    private Runnable onScanDone;

    private MarketListing purchaseTarget;
    private Runnable onPurchaseArrived;
    private Consumer<String> onError;

    private MarketScanner() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    // ---------------------------------------------------------------- publiczne API

    public List<MarketListing> getCache() {
        return cache;
    }

    public boolean isBusy() {
        return state != State.IDLE && state != State.DONE;
    }

    /** Pełne skanowanie od aktualnej/pierwszej strony aż do wyczerpania stron. */
    public void startFullScan(Consumer<ScanProgress> onProgress, Runnable onDone, Consumer<String> onError) {
        if (isBusy()) {
            onError.accept("Skanowanie już trwa.");
            return;
        }
        cache.clear();
        currentPage = 0;
        this.onProgress = onProgress;
        this.onScanDone = onDone;
        this.onError = onError;
        this.op = Op.SCAN;

        MinecraftClient client = MinecraftClient.getInstance();
        if (isRynekScreen(client.currentScreen)) {
            state = State.READING_PAGE;
        } else {
            sendOpenCommand(client);
            state = State.WAITING_FOR_OPEN;
        }
        ticksWaited = 0;
    }

    /**
     * Dochodzi do strony oferty, weryfikuje że to wciąż ta sama oferta, i klika.
     * Zakłada że kliknięcie w slot oferty = próba zakupu po stronie serwera
     * (dokładnie to, co robi ręczne kliknięcie w oryginalnym GUI). Jeśli twój
     * serwer wymaga np. shift-clicka albo ma osobne okno potwierdzenia,
     * to jest jedyne miejsce (wywołanie clickSlot poniżej), które trzeba zmienić.
     */
    public void purchase(MarketListing listing, Runnable onArrived, Consumer<String> onErr) {
        if (isBusy()) {
            onErr.accept("Inna operacja już trwa, poczekaj aż się skończy.");
            return;
        }
        this.purchaseTarget = listing;
        this.onPurchaseArrived = onArrived;
        this.onError = onErr;
        this.op = Op.PURCHASE;
        this.currentPage = 0;

        MinecraftClient client = MinecraftClient.getInstance();
        if (isRynekScreen(client.currentScreen)) {
            state = State.NAVIGATING;
        } else {
            sendOpenCommand(client);
            state = State.WAITING_FOR_OPEN;
        }
        ticksWaited = 0;
    }

    public void cancel() {
        state = State.IDLE;
        op = Op.NONE;
    }

    // ---------------------------------------------------------------- maszyna stanów (tick)

    private void tick(MinecraftClient client) {
        if (client.player == null) return;
        switch (state) {
            case IDLE, DONE -> {
            }
            case WAITING_FOR_OPEN -> tickWaitingForOpen(client);
            case READING_PAGE -> tickReadingPage(client);
            case WAITING_FOR_PAGE_CHANGE -> tickWaitingForPageChange(client);
            case NAVIGATING -> tickNavigating(client);
        }
    }

    private void tickWaitingForOpen(MinecraftClient client) {
        ticksWaited++;
        if (isRynekScreen(client.currentScreen)) {
            ticksWaited = 0;
            state = (op == Op.SCAN) ? State.READING_PAGE : State.NAVIGATING;
        } else if (ticksWaited > OPEN_TIMEOUT_TICKS) {
            fail("Nie udało się otworzyć GUI rynku (timeout ~5s). Sprawdź czy komenda to na pewno /rynek.");
        }
    }

    private void tickReadingPage(MinecraftClient client) {
        HandledScreen<?> screen = asRynekScreen(client.currentScreen);
        if (screen == null) {
            fail("GUI zamknięte w trakcie skanowania.");
            return;
        }
        ScreenHandler handler = screen.getScreenHandler();
        readPage(client, handler);

        if (onProgress != null) {
            onProgress.accept(new ScanProgress(currentPage + 1, cache.size()));
        }

        Slot next = findSlotByLore(client, handler, "następna strona");
        if (next == null || currentPage + 1 >= MAX_PAGES) {
            finishScan();
            return;
        }

        lastSignature = pageSignature(client, handler);
        clickSlot(client, handler, next.id);
        currentPage++;
        ticksWaited = 0;
        state = State.WAITING_FOR_PAGE_CHANGE;
    }

    private void tickWaitingForPageChange(MinecraftClient client) {
        ticksWaited++;
        HandledScreen<?> screen = asRynekScreen(client.currentScreen);
        if (screen == null) {
            fail("GUI rynku zamknęło się w trakcie zmiany strony.");
            return;
        }
        String sig = pageSignature(client, screen.getScreenHandler());
        if (!sig.equals(lastSignature)) {
            ticksWaited = 0;
            state = (op == Op.SCAN) ? State.READING_PAGE : State.NAVIGATING;
        } else if (ticksWaited > PAGE_CHANGE_TIMEOUT_TICKS) {
            if (op == Op.SCAN) {
                finishScan();
            } else {
                fail("Strona się nie zmieniła po kliknięciu - spróbuj ponownie.");
            }
        }
    }

    private void tickNavigating(MinecraftClient client) {
        HandledScreen<?> screen = asRynekScreen(client.currentScreen);
        if (screen == null) {
            fail("GUI rynku zamknęło się w trakcie nawigacji do oferty.");
            return;
        }
        ScreenHandler handler = screen.getScreenHandler();

        if (currentPage == purchaseTarget.page) {
            Slot slot = purchaseTarget.slotIndex < handler.slots.size() ? handler.slots.get(purchaseTarget.slotIndex) : null;
            if (slot == null) {
                fail("Nie znaleziono slotu " + purchaseTarget.slotIndex + " na stronie " + (purchaseTarget.page + 1) + ".");
                return;
            }
            ItemStack current = slot.getStack();
            MarketListing reparsed = ListingParser.parse(current, currentPage, purchaseTarget.slotIndex);
            boolean matches = reparsed != null && purchaseTarget.stillMatches(current, reparsed.seller, reparsed.priceRaw);

            if (!matches) {
                fail("Ta oferta już nie jest dostępna (ktoś kupił / wygasła / cena się zmieniła). Odśwież listę.");
                return;
            }

            clickSlot(client, handler, slot.id);
            state = State.DONE;
            op = Op.NONE;
            if (onPurchaseArrived != null) onPurchaseArrived.run();
            return;
        }

        Slot next = findSlotByLore(client, handler, "następna strona");
        if (next == null) {
            fail("Skończyły się strony (" + (currentPage + 1) + "), a oferta była na stronie "
                    + (purchaseTarget.page + 1) + " - ktoś ją prawdopodobnie kupił.");
            return;
        }
        lastSignature = pageSignature(client, handler);
        clickSlot(client, handler, next.id);
        currentPage++;
        ticksWaited = 0;
        state = State.WAITING_FOR_PAGE_CHANGE;
    }

    // ---------------------------------------------------------------- pomocnicze

    private void readPage(MinecraftClient client, ScreenHandler handler) {
        var playerInv = client.player.getInventory();
        for (Slot slot : handler.slots) {
            if (slot.inventory == playerInv) continue; // pomijamy własny ekwipunek gracza, czytamy tylko GUI sklepu
            ItemStack stack = slot.getStack();
            if (stack.isEmpty()) continue;
            MarketListing listing = ListingParser.parse(stack, currentPage, slot.id);
            if (listing == null) continue;
            boolean already = cache.stream().anyMatch(l -> l.page == listing.page && l.slotIndex == listing.slotIndex);
            if (!already) cache.add(listing);
        }
    }

    private Slot findSlotByLore(MinecraftClient client, ScreenHandler handler, String needleLowerCase) {
        var playerInv = client.player.getInventory();
        for (Slot slot : handler.slots) {
            if (slot.inventory == playerInv) continue;
            ItemStack stack = slot.getStack();
            if (stack.isEmpty()) continue;
            if (ListingParser.loreContains(stack, needleLowerCase)) return slot;
        }
        return null;
    }

    private String pageSignature(MinecraftClient client, ScreenHandler handler) {
        var playerInv = client.player.getInventory();
        StringBuilder sb = new StringBuilder();
        for (Slot slot : handler.slots) {
            if (slot.inventory == playerInv) continue;
            ItemStack stack = slot.getStack();
            sb.append(stack.isEmpty() ? "-" : stack.getName().getString()).append('|');
        }
        return sb.toString();
    }

    private void clickSlot(MinecraftClient client, ScreenHandler handler, int slotId) {
        client.interactionManager.clickSlot(handler.syncId, slotId, 0, SlotActionType.PICKUP, client.player);
    }

    private boolean isRynekScreen(Screen screen) {
        return asRynekScreen(screen) != null;
    }

    private HandledScreen<?> asRynekScreen(Screen screen) {
        if (!(screen instanceof HandledScreen<?> hs)) return null;
        String title = hs.getTitle().getString();
        return title.toLowerCase().contains("rynek") ? hs : null;
    }

    private void sendOpenCommand(MinecraftClient client) {
        if (client.player != null) {
            client.player.networkHandler.sendChatCommand("rynek");
        }
    }

    private void finishScan() {
        state = State.DONE;
        op = Op.NONE;
        if (onScanDone != null) onScanDone.run();
    }

    private void fail(String message) {
        state = State.IDLE;
        op = Op.NONE;
        if (onError != null) onError.accept(message);
    }
}
