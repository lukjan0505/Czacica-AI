# Czacica AI dla Lenovo Yoga Tab Plus TB520FU

Testowa kompilacja [GenieX Chat Android](https://github.com/qualcomm/ai-hub-apps/tree/fc773fe6bf8845239b9b2b3ee4c4920f9373eb18/geniex_chat_android) z GenieX 0.13.0. Kod źródłowy i licencja aplikacji pochodzą z repozytorium Qualcomm AI Hub Apps. Wersja Czacica Power 2.1 używa pakietu `pl.czacica.geniex.lenovo.power`. Instaluje się obok AI, Live i Diagnostics. Dane modeli w tych aplikacjach są odseparowane. Kompilacje debug z kolejnych uruchomień Actions mogą mieć różne klucze podpisu.

## Pierwszy pomiar

1. W [Actions](https://github.com/lukjan0505/Czacica-AI/actions) wybierz udaną kompilację i pobierz archiwum Czacica-Power-GenieX-0.13.0. Rozpakuj je i zainstaluj Czacica-Power.apk.
2. Wybierz gemma-4-E4B-it (GGUF, Google QAT). Pobierz model, jeśli go brakuje. Wybierz Load → NPU → OK.
3. Po ostygnięciu urządzenia wyślij krótkie pytanie, np. „W trzech zdaniach wyjaśnij działanie ACK w TCP”. Pozostaw aplikację widoczną podczas pomiaru.
4. Otwórz **Raport i próbki**. Przycisk **Kopiuj** zapisuje raport w schowku. Raport zawiera model urządzenia, wersję systemu, nazwę modelu AI i pomiary. Pomija treść rozmowy i surowy log. Ostatni wynik pozostaje w pamięci do rozpoczęcia następnego pomiaru, załadowania modelu lub odtworzenia widoku.

## Moc NPU

Przycisk **Moc NPU** zapamiętuje wybór lokalnie. Domyślny profil Czacicy to balanced. Dla załadowanego modelu zakończ odpowiedź, wybierz Unload → Load → NPU. Zmiana dotyczy następnego ładowania. Wybór CPU lub GPU nie korzysta z tego profilu.

| Poziom | Identyfikator GenieX |
|---|---|
| 1 | low_power_saver |
| 2 | power_saver |
| 3 | high_power_saver |
| 4 | low_balanced |
| 5 | balanced |
| 6 | high_performance |
| 7 | sustained_high_performance |
| 8 | burst |

„Moc przy Load” oznacza żądanie wysłane do GenieX. „HTP” oznacza ostatni rozpoznany wpis o trybie sesji od ładowania. Profil nie jest pomiarem watów ani gwarancją określonej temperatury. Przy braku wpisu sprawdź liczbę operacji w raporcie.

## Interpretacja

| Pole | Co mierzy |
|---|---|
| Wybór | Żądanie przy ładowaniu i identyfikator wtyczki. |
| Hexagon | Wersja zgłoszona przez backend ggml-hex. Przy błędzie odczytu lub ograniczeniu zakresu wersja pozostaje nieustalona. |
| Kanał SDK | 0 oznacza poprawną rejestrację funkcji odbierającej log. Kody ujemne wskazują problem z załadowaniem biblioteki, symbolami lub konfiguracją. |
| Sesja i bufory | Sesja pochodzi z bieżącego procesu. Rozmiary buforów to suma rozpoznanych wpisów od ładowania. Warstwy poza CPU dotyczą wszystkich akceleratorów łącznie. |
| HTP wykonał operacje | Odebrano rekord OPBATCH z dodatnią liczbą operacji i czasem w okresie od wysłania do zakończenia odpowiedzi. Wynik dotyczy całej odpowiedzi, w tym przetwarzania promptu. |
| Suma czasu partii / czas odpowiedzi | Pomiar obejmuje czas obsługi partii raportowany przez HTP. Równoległe partie mogą się nakładać. Nie określa procentu zajętych jednostek obliczeniowych. |
| Fallback | Licznik wybranych jawnych komunikatów o przejściu na CPU. Część operacji może działać na CPU bez ostrzeżenia. Zero sygnałów HTP pozostawia wynik nierozstrzygnięty. |
| Odczyt systemowy | Tylko jawnie dostępne procenty z devfreq i KGSL oraz nazwane strefy termiczne z sysfs. Kreska oznacza brak pomiaru. CDSP pozostaje pod własną nazwą. |
| CPU, RAM | 100% CPU odpowiada jednemu rdzeniowi. RSS to pamięć rezydentna całego procesu wraz ze stronami współdzielonymi. Pamięć zajęta systemu to całkowita pomniejszona o dostępną. |
| Wykres | Fragmenty tekstu na sekundę. Wynik końcowy pochodzi z profilu GenieX w tokenach. Profilowanie powoduje dodatkowy narzut. |

Pomiary panelu przebiegają mniej więcej co sekundę w widocznym oknie. Throttling jest raportowany. Czacica nie blokuje wysyłania i nie wywołuje automatycznego Stop. Ręczny Stop i ochrona termiczna systemu pozostają dostępne. Zwijanie panelu zachowuje pomiary. Do raportu trafia maksymalnie 120 próbek, odczyty czujników są asynchroniczne.

## Źródła i testy

- [Warstwa pomiarowa](live/probe.cpp) korzysta z [GenieX 0.13.0](https://github.com/qualcomm/GenieX/blob/v0.13.0/sdk/src/ml.cpp) i formatu [profilera Hexagon](https://github.com/ggml-org/llama.cpp/blob/56354d960f6da37d0de1d52f3cc5254b24298423/ggml/src/ggml-hexagon/ggml-hexagon.cpp).
- [Odczyty Androida](live/Probe.kt) i [panel](live/LivePanel.kt) integruje [workflow](.github/workflows/czacica.yml). Actions sprawdza parser na syntetycznych rekordach, buduje bibliotekę ARM64 i APK, sprawdza podpis, pakiet oraz symbole API. Potwierdzenie wykonania operacji wymaga raportu z urządzenia.
