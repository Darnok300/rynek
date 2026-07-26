package pl.bartosz.rynekhelper.scan;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import pl.bartosz.rynekhelper.data.MarketListing;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Zamienia ItemStack z jednego slotu GUI /rynek na MarketListing.
 * <p>
 * Celowo NIE zakłada sztywnej liczby/kolejności linijek - różne typy
 * przedmiotów (zbroja z enchantami, narzędzie ze statami, "Flaga Państwa"
 * z samym opisem) mają różny układ. Jedyne stałe pola to stopka
 * (Wystawił / Cena / Item wygaśnie za), która powtarza się identycznie
 * na wszystkich typach - to na niej opiera się parsowanie.
 * <p>
 * Jeśli w locie nie znajdzie się jednocześnie "Wystawił" i "Cena", zwracamy
 * null - to oznacza że slot to prawdopodobnie przycisk sterujący (strzałka
 * strony, sortowanie, "?"), a nie realna oferta.
 */
public final class ListingParser {

    private static final Pattern SELLER_PATTERN = Pattern.compile("(?i)wystawi[łl]\\s*:\\s*(.+)");
    private static final Pattern PRICE_PATTERN = Pattern.compile("(?i)cena\\s*:\\s*([0-9.,]+)\\s*\\$?");
    private static final Pattern EXPIRES_PATTERN = Pattern.compile("(?i)wyga[śs]nie za\\s*:?\\s*(.+)");

    private ListingParser() {
    }

    public static MarketListing parse(ItemStack stack, int page, int slotIndex) {
        if (stack == null || stack.isEmpty()) return null;

        String displayName = stack.getName().getString();
        List<String> loreLines = extractLoreLines(stack);

        String seller = null;
        String priceRaw = null;
        long priceValue = -1;
        String expiresIn = null;

        for (String line : loreLines) {
            String trimmed = stripLeadingBullet(line.trim());
            if (trimmed.isEmpty()) continue;

            Matcher sellerMatch = SELLER_PATTERN.matcher(trimmed);
            if (seller == null && sellerMatch.matches()) {
                seller = sellerMatch.group(1).trim();
                continue;
            }

            Matcher priceMatch = PRICE_PATTERN.matcher(trimmed);
            if (priceRaw == null && priceMatch.find()) {
                priceRaw = trimmed;
                priceValue = parsePrice(priceMatch.group(1));
                continue;
            }

            Matcher expiresMatch = EXPIRES_PATTERN.matcher(trimmed);
            if (expiresIn == null && expiresMatch.matches()) {
                expiresIn = expiresMatch.group(1).trim();
            }
        }

        // Brak sprzedawcy LUB brak ceny => to nie jest oferta (np. przycisk "następna strona", ikona pomocy).
        if (seller == null || priceRaw == null) {
            return null;
        }

        return new MarketListing(stack, displayName, loreLines, seller, priceRaw, priceValue,
                expiresIn == null ? "?" : expiresIn, page, slotIndex);
    }

    /** Zwraca surowe (plain-text) linijki lore, w kolejności, bez kodów formatowania. */
    public static List<String> extractLoreLines(ItemStack stack) {
        List<String> out = new ArrayList<>();
        LoreComponent lore = stack.get(DataComponentTypes.LORE);
        if (lore == null) return out;
        for (Text line : lore.lines()) {
            out.add(line.getString());
        }
        return out;
    }

    /** Szuka w danym ItemStacku linijki lore zawierającej podany fragment (bez uwzględniania wielkości liter). */
    public static boolean loreContains(ItemStack stack, String needleLowerCase) {
        for (String line : extractLoreLines(stack)) {
            if (line.toLowerCase().contains(needleLowerCase)) return true;
        }
        // nazwa przedmiotu też może zawierać frazę (np. przycisk "Następna strona" jako nazwa, nie lore)
        return stack.getName().getString().toLowerCase().contains(needleLowerCase);
    }

    private static String stripLeadingBullet(String s) {
        // usuwa wiodące "•", "-", spacje itp. przed np. "Wystawił:"
        return s.replaceFirst("^[•\\-*\\s]+", "");
    }

    private static long parsePrice(String numeric) {
        try {
            String cleaned = numeric.replace(",", "").replace(".", "").trim();
            if (cleaned.isEmpty()) return -1;
            return Long.parseLong(cleaned);
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
