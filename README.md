# Czacica AI dla Lenovo Yoga Tab Plus TB520FU

Testowa kompilacja [GenieX Chat Android](https://github.com/qualcomm/ai-hub-apps/tree/fc773fe6bf8845239b9b2b3ee4c4920f9373eb18/geniex_chat_android) z GenieX 0.13.0. Kod źródłowy i licencja aplikacji pochodzą z repozytorium Qualcomm AI Hub Apps. Pakiet Android to `pl.czacica.geniex.lenovo.live`.

W zakładce Actions wybierz udaną kompilację i pobierz archiwum z sekcji Artifacts. Rozpakuj je na tablecie. Plik Czacica-Live.apk zawiera aplikację, modele pobiera się oddzielnie. Podpis debug może się zmieniać między kompilacjami. Przed ewentualną reinstalacją zabezpiecz lokalne dane.

Obsługa NPU SM8650 pozostaje eksperymentalna. Sprawdzenie podpisu i bibliotek ARM64 nie potwierdza jeszcze działania na tablecie.


## Czacica Live

Wersja diagnostyczna instaluje się obok Czacicy AI. Każda ma oddzielne dane. Jeśli model nie jest widoczny jako pobrany, użyj Download w nowej aplikacji. Wybierz gemma-4-E4B-it (GGUF, Google QAT), Load i NPU. Po ostygnięciu urządzenia wyślij krótkie pytanie. Dotknij nagłówka panelu, żeby zwinąć lub rozwinąć szczegóły. Dolną część ze wskazaniami można przewijać.

### Jak czytać pomiary

- Wykres przedstawia do 60 ostatnich próbek tempa napływania fragmentów odpowiedzi, zwykle co sekundę. Skala dopasowuje się do maksimum. Czas do pierwszego fragmentu obejmuje przygotowanie zapytania. Po zakończeniu pole Wynik SDK podaje tok/s i TTFT raportowane przez GenieX.
- CPU procesu może przekraczać 100% przy pracy wielowątkowej. RAM to dostępna pamięć systemu. Szczyt sesji oznacza najwyższy zaobserwowany poziom ograniczeń podczas odpowiedzi. Prognoza Androida na 10 sekund może być niedostępna.
- Panel próbuje odczytać nazwane strefy termiczne z sysfs. Zachowuje nazwy producenta. Brak odczytu może wynikać z uprawnień Androida. Temperatura CDSP nie stanowi pomiaru obciążenia NPU.
- Wybór oznacza urządzenie żądane przy ładowaniu. Panel lokalnie szuka sygnałów w logach własnego procesu od momentu ładowania. Wpis sesji HTP0, przydział bufora i liczba warstw poza CPU to osobne przesłanki. Żadna nie mierzy udziału operacji wykonanych na NPU. Liczba warstw może obejmować GPU. Brak pasujących logów pozostawia wynik nierozstrzygnięty.

Kod panelu znajduje się w [LivePanel.kt](live/LivePanel.kt). [Workflow](.github/workflows/czacica.yml) dodaje go do aplikacji Qualcomm, podłącza zdarzenia i sprawdza pakiet oraz podpis.
