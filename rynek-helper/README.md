# Rynek Helper

Klient Fabric do 1.21.11, który czyta GUI `/rynek` bezpośrednio (przez oficjalne
API ekranu/slotów - **zero mixinów, zero ingerencji w sieć**), pokazuje to
w ładniejszym, przeszukiwalnym i sortowalnym oknie, i pozwala kupować z
potwierdzeniem (nazwa + cena + przycisk "Kup").

## Budowanie

Wymaga JDK 21.

```
./gradlew build
```

Gotowy jar będzie w `build/libs/rynek-helper-1.0.0.jar`. Wrzuć go do folderu
`mods` obok Fabric API (już go masz z poprzedniej paczki).

Jeśli `gradlew` się nie wywoła (brak uprawnień) na Linuksie/macOS:
```
chmod +x gradlew
./gradlew build
```

## Jak używać

1. Wejdź na serwer, przypisz klawisz w **Opcje -> Sterowanie -> Rynek Helper**
   (celowo zostawiłem go domyślnie nieprzypisany, żeby nic nie nadpisać).
2. Naciśnij ten klawisz -> otwiera się okno przeglądarki.
3. "Skanuj rynek" - otworzy `/rynek` i przejdzie przez wszystkie strony,
   zbierając oferty do pamięci (dane trzymane tylko w RAM, nie na dysku).
4. Szukaj po nazwie, sortuj po cenie/nazwie, kliknij ofertę -> okno
   potwierdzenia -> "Kup" -> mod sam dochodzi do właściwej strony,
   **ponownie sprawdza czy oferta wciąż tam jest** (żeby nie kliknąć w ciemno
   jeśli ktoś ją kupił w międzyczasie) i dopiero wtedy klika.

## Jak to działa (bez sztuczek sieciowych)

- Wykrywanie GUI: nasłuch `ScreenEvents`/zwykłe sprawdzenie tytułu otwartego
  ekranu pod kątem słowa "rynek".
- Odczyt ofert: `ScreenHandler.slots` -> `ItemStack` -> komponent `Lore` ->
  zwykły tekst. To dokładnie to samo, co widzisz w grze, tylko odczytane
  programowo zamiast wzrokiem.
- Kolejna strona: mod **szuka slotu, którego lore zawiera "następna strona"**
  i klika w niego - nie zgaduje numeru slotu, więc przetrwa zmianę layoutu.
- Zakup: `ClientPlayerInteractionManager.clickSlot(...)` - dokładnie to samo
  wywołanie, które silnik gry robi, gdy sam klikasz myszką.

## Miejsca, które mogą wymagać drobnej poprawki

Nie mam tu środowiska z Minecraftem/Yarn, więc nie skompilowałem tego
naprawdę - składnia jest sprawdzona (zbalansowane nawiasy, spójne typy),
ale nazwy metod w mapowaniach Yarn czasem drobnie dryfują między
buildami. Jeśli `./gradlew build` się wywali, najpewniej w jednym z tych
miejsc (IDE z podłączonymi źródłami Minecrafta pokaże czerwoną linijkę
od razu):

1. **`ListingParser.java`** - `stack.get(DataComponentTypes.LORE)` i
   `LoreComponent.lines()`. To API komponentów (od 1.20.5) - nazwa klasy
   `LoreComponent`/`DataComponentTypes.LORE` powinna być stabilna, ale
   gdyby coś się zmieniło, to jedyne miejsce do poprawy.
2. **`MarketScanner.java`** - `client.interactionManager.clickSlot(syncId, slotId, button, actionType, player)`
   oraz `player.networkHandler.sendChatCommand("rynek")`. Kolejność
   parametrów `clickSlot` bywa źródłem drobnych różnic między wersjami.
3. **Założenie o zakupie** (`MarketScanner.purchase`, komentarz przy
   `clickSlot`): zakładam że lewy klik w ofertę = próba zakupu po stronie
   serwera, dokładnie jak ręcznie. Jeśli twój serwer robi coś innego
   (np. shift-klik, prawy klik na inne info), to jedno wywołanie do zmiany.
4. **Fraza "następna strona"** (`MarketScanner`, dwa wystąpienia w
   `findSlotByLore`) - jeśli twój serwer używa innego tekstu na przycisku
   (np. samo "Dalej" albo strzałka bez podpisu), podmień string.

Żadne z tych miejsc nie wymaga przepisywania architektury - to pojedyncze
linijki, nie struktura.

## Bezpieczeństwo / dobre praktyki

- Między kliknięciami stron jest odstęp (~200ms w oczekiwaniu na zmianę
  treści) - nie młóci serwera kliknięciami.
- Zero mixinów w sieć, zero ukrywania kodu, zero webhooków. Cały kod jest
  tu, w tych plikach, nic więcej.
- Warto sprawdzić regulamin serwera pod kątem automatyzacji nawigacji w GUI,
  zanim zaczniesz używać pełnego skanu regularnie.
