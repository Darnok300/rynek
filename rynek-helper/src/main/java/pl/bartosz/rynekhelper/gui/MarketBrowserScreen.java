package pl.bartosz.rynekhelper.gui;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import pl.bartosz.rynekhelper.data.MarketListing;
import pl.bartosz.rynekhelper.scan.MarketScanner;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Własna, ręcznie rysowana lista przewijana zamiast wyciągania Minecraftowego
 * ElementListWidget - te klasy dość mocno zmieniają sygnatury między wersjami,
 * a to co poniżej opiera się tylko o stabilne, podstawowe API (DrawContext,
 * współrzędne myszy), więc powinno przetrwać aktualizacje bez poprawek.
 */
public class MarketBrowserScreen extends Screen {

    private enum SortMode {PRICE_ASC, PRICE_DESC, NAME}

    private static final int ROW_HEIGHT = 24;
    private static final int LIST_TOP = 56;
    private static final int LIST_BOTTOM_MARGIN = 34;

    private TextFieldWidget searchField;
    private ButtonWidget scanButton;
    private ButtonWidget sortButton;

    private SortMode sortMode = SortMode.PRICE_ASC;
    private double scrollOffset = 0;
    private String statusText = "Brak danych - kliknij \"Skanuj rynek\".";
    private boolean statusIsError = false;

    public MarketBrowserScreen() {
        super(Text.literal("Rynek Helper"));
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;

        searchField = new TextFieldWidget(this.textRenderer, centerX - 150, 24, 200, 20, Text.literal("Szukaj"));
        searchField.setPlaceholder(Text.literal("Szukaj po nazwie..."));
        searchField.setMaxLength(64);
        addDrawableChild(searchField);
        setInitialFocus(searchField);

        sortButton = ButtonWidget.builder(sortLabel(), b -> cycleSort())
                .dimensions(centerX + 55, 24, 95, 20)
                .build();
        addDrawableChild(sortButton);

        scanButton = ButtonWidget.builder(Text.literal("Skanuj rynek"), b -> startScan())
                .dimensions(centerX - 245, 24, 90, 20)
                .build();
        addDrawableChild(scanButton);

        addDrawableChild(ButtonWidget.builder(Text.literal("Zamknij"), b -> close())
                .dimensions(centerX - 40, this.height - 26, 80, 20)
                .build());

        if (!MarketScanner.INSTANCE.getCache().isEmpty()) {
            statusText = "Załadowano " + MarketScanner.INSTANCE.getCache().size() + " ofert z ostatniego skanu.";
            statusIsError = false;
        }
    }

    private Text sortLabel() {
        String label = switch (sortMode) {
            case PRICE_ASC -> "Cena: rosnąco";
            case PRICE_DESC -> "Cena: malejąco";
            case NAME -> "Nazwa: A-Z";
        };
        return Text.literal(label);
    }

    private void cycleSort() {
        sortMode = switch (sortMode) {
            case PRICE_ASC -> SortMode.PRICE_DESC;
            case PRICE_DESC -> SortMode.NAME;
            case NAME -> SortMode.PRICE_ASC;
        };
        sortButton.setMessage(sortLabel());
    }

    private void startScan() {
        if (MarketScanner.INSTANCE.isBusy()) return;
        scanButton.active = false;
        statusIsError = false;
        statusText = "Otwieram /rynek...";

        MarketScanner.INSTANCE.startFullScan(
                progress -> statusText = "Skanuję stronę " + progress.currentPage() + " - znaleziono " + progress.foundSoFar() + " ofert...",
                () -> {
                    scanButton.active = true;
                    statusText = "Gotowe - " + MarketScanner.INSTANCE.getCache().size() + " ofert. Możesz zamknąć /rynek, dane zostają w pamięci.";
                    statusIsError = false;
                },
                error -> {
                    scanButton.active = true;
                    statusText = error;
                    statusIsError = true;
                }
        );
    }

    /** Aktualna, przefiltrowana i posortowana lista - liczona na bieżąco, bo skan może trwać w tle. */
    private List<MarketListing> currentView() {
        String query = searchField == null ? "" : searchField.getText().trim().toLowerCase();
        List<MarketListing> view = new ArrayList<>(MarketScanner.INSTANCE.getCache());
        if (!query.isEmpty()) {
            view.removeIf(l -> !l.displayName.toLowerCase().contains(query));
        }
        Comparator<MarketListing> cmp = switch (sortMode) {
            case PRICE_ASC -> Comparator.comparingLong(l -> l.priceValue);
            case PRICE_DESC -> Comparator.comparingLong((MarketListing l) -> l.priceValue).reversed();
            case NAME -> Comparator.comparing(l -> l.displayName.toLowerCase());
        };
        view.sort(cmp);
        return view;
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        this.renderBackground(context, mouseX, mouseY, delta);

        List<MarketListing> view = currentView();
        int listBottom = this.height - LIST_BOTTOM_MARGIN;
        int listLeft = this.width / 2 - 180;
        int listWidth = 360;

        context.enableScissor(listLeft, LIST_TOP, listLeft + listWidth, listBottom);
        int y = LIST_TOP - (int) scrollOffset;
        for (MarketListing listing : view) {
            if (y + ROW_HEIGHT >= LIST_TOP && y <= listBottom) {
                drawRow(context, listing, listLeft, y, listWidth, mouseX, mouseY);
            }
            y += ROW_HEIGHT;
        }
        context.disableScissor();

        super.render(context, mouseX, mouseY, delta);

        context.drawCenteredTextWithShadow(textRenderer, Text.literal(statusText),
                this.width / 2, this.height - LIST_BOTTOM_MARGIN + 12, statusIsError ? 0xFF5555 : 0xAAAAAA);

        if (view.isEmpty() && !MarketScanner.INSTANCE.getCache().isEmpty()) {
            context.drawCenteredTextWithShadow(textRenderer, Text.literal("Brak wyników dla \"" + searchField.getText() + "\""),
                    this.width / 2, (LIST_TOP + listBottom) / 2, 0x888888);
        }
    }

    private void drawRow(DrawContext context, MarketListing listing, int x, int y, int width, int mouseX, int mouseY) {
        boolean hovered = mouseX >= x && mouseX <= x + width && mouseY >= y && mouseY <= y + ROW_HEIGHT;
        if (hovered) {
            context.fill(x, y, x + width, y + ROW_HEIGHT, 0x40FFFFFF);
        }

        context.drawItem(listing.stack, x + 2, y + 3);

        context.drawTextWithShadow(textRenderer, Text.literal(trim(listing.displayName, 24)), x + 22, y + 2, 0xFFFFFF);
        context.drawTextWithShadow(textRenderer, Text.literal(listing.seller), x + 22, y + 12, 0x888888);

        Text price = Text.literal(listing.priceRaw);
        int priceWidth = textRenderer.getWidth(price);
        context.drawTextWithShadow(textRenderer, price, x + width - priceWidth - 4, y + 8, 0x55FF55);
    }

    private static String trim(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int listBottom = this.height - LIST_BOTTOM_MARGIN;
        int listLeft = this.width / 2 - 180;
        int listWidth = 360;

        if (mouseX >= listLeft && mouseX <= listLeft + listWidth && mouseY >= LIST_TOP && mouseY <= listBottom) {
            List<MarketListing> view = currentView();
            int relativeY = (int) (mouseY - LIST_TOP + scrollOffset);
            int index = relativeY / ROW_HEIGHT;
            if (index >= 0 && index < view.size()) {
                MarketListing chosen = view.get(index);
                if (client != null) client.setScreen(new PurchaseConfirmScreen(this, chosen));
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        List<MarketListing> view = currentView();
        int contentHeight = view.size() * ROW_HEIGHT;
        int viewportHeight = (this.height - LIST_BOTTOM_MARGIN) - LIST_TOP;
        double maxScroll = Math.max(0, contentHeight - viewportHeight);

        scrollOffset -= verticalAmount * ROW_HEIGHT;
        scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset));
        return true;
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return true;
    }
}
