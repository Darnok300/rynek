package pl.bartosz.rynekhelper.data;

import net.minecraft.item.ItemStack;

import java.util.List;

/**
 * Jedna sparsowana oferta z GUI /rynek.
 * <p>
 * Przechowuje zarówno wyciągnięte pola (sprzedawca, cena, wygaśnięcie),
 * jak i pełen surowy tekst lore - dzięki temu nawet jeśli parser nie
 * rozpozna jakiejś sekcji (nowy typ przedmiotu, inny układ), użytkownik
 * i tak zobaczy wszystko w podglądzie.
 */
public final class MarketListing {

    /** Kopia ItemStacka z danego slotu - używana do renderowania ikony i jako "źródło prawdy" przy weryfikacji przed zakupem. */
    public final ItemStack stack;

    /** Nazwa przedmiotu, plain text (bez kodów formatowania). */
    public final String displayName;

    /** Wszystkie linijki lore, plain text, w oryginalnej kolejności - do wyświetlenia w podglądzie. */
    public final List<String> loreLines;

    public final String seller;
    public final String priceRaw;
    /** Cena jako liczba (do sortowania); -1 jeśli nie udało się sparsować. */
    public final long priceValue;

    public final String expiresIn;

    /** Numer strony (0-indeks), na której znaleziono ofertę - potrzebne do nawigacji przy zakupie. */
    public final int page;
    /** Indeks slotu w ScreenHandlerze na tej stronie. */
    public final int slotIndex;

    public MarketListing(ItemStack stack, String displayName, List<String> loreLines,
                          String seller, String priceRaw, long priceValue, String expiresIn,
                          int page, int slotIndex) {
        this.stack = stack;
        this.displayName = displayName;
        this.loreLines = loreLines;
        this.seller = seller;
        this.priceRaw = priceRaw;
        this.priceValue = priceValue;
        this.expiresIn = expiresIn;
        this.page = page;
        this.slotIndex = slotIndex;
    }

    /**
     * Czy ta oferta wciąż odpowiada temu, co jest aktualnie w danym slocie.
     * Używane jako zabezpieczenie tuż przed wysłaniem kliknięcia zakupu -
     * jeśli ktoś zdążył kupić/oferta wygasła między skanem a zakupem, NIE klikamy w ciemno.
     */
    public boolean stillMatches(ItemStack currentStack, String currentSeller, String currentPriceRaw) {
        if (currentStack == null || currentStack.isEmpty()) return false;
        return displayName.equals(plainName(currentStack))
                && seller.equals(currentSeller)
                && priceRaw.equals(currentPriceRaw);
    }

    public static String plainName(ItemStack stack) {
        return stack.getName().getString();
    }
}
