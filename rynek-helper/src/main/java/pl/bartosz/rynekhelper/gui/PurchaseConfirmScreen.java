package pl.bartosz.rynekhelper.gui;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import pl.bartosz.rynekhelper.data.MarketListing;
import pl.bartosz.rynekhelper.scan.MarketScanner;

/**
 * Prosty modal: nazwa + sprzedawca + cena, i dwa przyciski. Kupno faktycznie
 * następuje dopiero po kliknięciu "Kup" - dopiero wtedy MarketScanner nawiguje
 * do właściwej strony, ponownie weryfikuje ofertę i klika.
 */
public class PurchaseConfirmScreen extends Screen {

    private final Screen parent;
    private final MarketListing listing;

    private ButtonWidget confirmButton;
    private ButtonWidget cancelButton;
    private String statusMessage = null;
    private boolean statusIsError = false;
    private boolean working = false;

    public PurchaseConfirmScreen(Screen parent, MarketListing listing) {
        super(Text.literal("Potwierdź zakup"));
        this.parent = parent;
        this.listing = listing;
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int boxTop = this.height / 2 - 50;

        confirmButton = ButtonWidget.builder(Text.literal("Kup za " + listing.priceRaw), b -> confirm())
                .dimensions(centerX - 100, boxTop + 90, 95, 20)
                .build();
        cancelButton = ButtonWidget.builder(Text.literal("Anuluj"), b -> close())
                .dimensions(centerX + 5, boxTop + 90, 95, 20)
                .build();

        addDrawableChild(confirmButton);
        addDrawableChild(cancelButton);
    }

    private void confirm() {
        if (working) return;
        working = true;
        confirmButton.active = false;
        cancelButton.active = false;
        statusMessage = "Nawiguję do oferty...";
        statusIsError = false;

        MarketScanner.INSTANCE.purchase(listing, () -> {
            statusMessage = "Zakup wysłany - sprawdź czat serwera.";
            statusIsError = false;
            working = false;
            // Zamykamy z małym opóźnieniem wizualnym nie jest tu potrzebne - po prostu wracamy od razu,
            // gracz i tak zobaczy potwierdzenie/błąd serwera na czacie w prawdziwym GUI.
            if (client != null) client.setScreen(parent);
        }, error -> {
            statusMessage = error;
            statusIsError = true;
            working = false;
            confirmButton.active = true;
            cancelButton.active = true;
        });
    }

    @Override
    public void close() {
        if (client != null) client.setScreen(parent);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);

        int centerX = this.width / 2;
        int boxTop = this.height / 2 - 50;

        context.drawCenteredTextWithShadow(textRenderer, Text.literal("Potwierdź zakup"), centerX, boxTop, 0xFFFFFF);

        context.drawItem(listing.stack, centerX - 90, boxTop + 20);
        context.drawCenteredTextWithShadow(textRenderer, Text.literal(listing.displayName), centerX + 10, boxTop + 22, 0xFFFF55);
        context.drawCenteredTextWithShadow(textRenderer, Text.literal("Sprzedawca: " + listing.seller), centerX, boxTop + 40, 0xAAAAAA);
        context.drawCenteredTextWithShadow(textRenderer, Text.literal("Cena: " + listing.priceRaw), centerX, boxTop + 52, 0x55FF55);
        context.drawCenteredTextWithShadow(textRenderer, Text.literal("Wygasa za: " + listing.expiresIn), centerX, boxTop + 64, 0x888888);

        if (statusMessage != null) {
            int color = statusIsError ? 0xFF5555 : 0xFFFF55;
            context.drawCenteredTextWithShadow(textRenderer, Text.literal(statusMessage), centerX, boxTop + 118, color);
        }
    }
}
