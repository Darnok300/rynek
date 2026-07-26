package pl.bartosz.rynekhelper;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import pl.bartosz.rynekhelper.gui.MarketBrowserScreen;
import pl.bartosz.rynekhelper.scan.MarketScanner;

public class RynekHelperClient implements ClientModInitializer {

    private KeyBinding openBrowserKey;

    @Override
    public void onInitializeClient() {
        // samo odwołanie do INSTANCE wystarczy, żeby MarketScanner zarejestrował
        // swój listener ticku (singleton inicjalizowany leniwie przy pierwszym użyciu)
        MarketScanner.INSTANCE.isBusy();

        // Celowo domyślnie NIEPRZYPISANY klawisz (GLFW_KEY_UNKNOWN) - żeby nie
        // nadpisać cichcem jakiegoś klawisza, którego już używasz w innym modzie.
        // Przypisz go sam w: Opcje -> Sterowanie -> Rynek Helper.
        openBrowserKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.rynekhelper.open_browser",
                InputUtil.Type.KEYSYM,
                InputUtil.UNKNOWN_KEY.getCode(),
                "category.rynekhelper"
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openBrowserKey.wasPressed()) {
                if (client.currentScreen == null) {
                    client.setScreen(new MarketBrowserScreen());
                }
            }
        });
    }
}
