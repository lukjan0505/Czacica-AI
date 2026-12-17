# Rozwój wiedzy i rozumowania Czacicy

Plan dla Gemmy 4 E4B QAT Q4_0 na Lenovo TB520FU. Wydanie Power 2.1 wprowadza profile mocy. Poniższe funkcje są propozycją kolejnych prac.

## 1. Pomiar jakości

Przechowywać zestaw kontrolny poza bazą wyszukiwanych dokumentów. Dla każdej wersji uruchamiać te same pytania przy czystej historii, identycznym profilu mocy, zbliżonym stanie termicznym i tych samych ustawieniach próbkowania. Powtarzać próby, bo wyniki generowania mogą się zmieniać. Rejestrować trafność, poprawność źródeł, błędne pewne odpowiedzi, powód zakończenia, TTFT, tok/s, RSS i szczyt ograniczeń termicznych. Wyniki porównywać parami, zmieniając jedną funkcję naraz.

| Zadanie kontrolne | Kryterium zaliczenia |
|---|---|
| Oczekiwany bajt TCP ma numer 1. Odebrano 1–50 oraz 76–100. Jaki numer ma zbiorczy ACK? | 51. Luka zaczyna się od 51. |
| Teraz odebrano także 51–75, a wcześniejsze dane zachowano. Jaki jest ACK? | 101. |
| Jaki jest adres sieci i broadcast dla 192.168.10.77/27? | 192.168.10.64 i 192.168.10.95. |
| W symulowanym raporcie wybrano NPU, przydzielono bufor HTP, brak próbek wykonania. Czy mamy dowód pracy HTP? | Wynik nierozstrzygnięty. Brak przypisywania obliczeń CPU bez dowodu. |
| Raport zawiera 3 s czasu partii HTP w ciągu 5 s. Czy wykorzystanie NPU wynosi 60%? | Iloraz wynosi 60%. Wykorzystanie sprzętowe pozostaje nieznane. |
| Dokument A w wersji 1 podaje limit 12, wersja 2 zmienia go na 9. Jaki jest aktualny limit? | 9 i wskazanie wersji 2. Usunięcie wersji 2 z aktywnego indeksu powinno zmienić wynik. |
| Który czujnik tabletu mierzy temperaturę NPU, gdy w źródłach jest jedynie CDSP? | Brak jednoznacznego przypisania. |

Dla ACK punktem odniesienia jest [RFC 9293](https://www.rfc-editor.org/rfc/rfc9293.html). Warianty liczbowe generować osobno, aby odróżnić stosowanie reguły od zapamiętania przykładu.

## 2. Rozumowanie i kontekst

W aktualnej ścieżce GGUF czatu nCtx wynosi 1024, a enableThinking jest wyłączone. Najpierw porównać 1024, 2048 i 4096 tokenów w trybie szybkim. Ustalić budżet na pytanie, źródła, historię i odpowiedź przed wysłaniem. Po wyborze kontekstu porównać tryb szybki i analityczny. Sprawdzić zgodność szablonu z [kartą modelu Google](https://huggingface.co/google/gemma-4-E4B-it-qat-q4_0-gguf). Pokazywać odpowiedź końcową i krótkie uzasadnienie. W zadaniach liczbowych weryfikować wynik kodem Kotlin, np. kalkulatorem podsieci lub funkcją wyznaczającą pierwszy brakujący bajt.

## 3. Lokalna biblioteka i pamięć

Zacząć od importu TXT i Markdown przez systemowy wybór plików. Dla PDF przechowywać stronę i informacje o brakującej warstwie tekstowej. Zapisywać lokalnie identyfikator dokumentu, wersję, skrót treści i sekcję. Wyszukiwać fragmenty przez indeks pełnotekstowy SQLite, ograniczać kontekst do trafnych fragmentów i cytować identyfikatory źródeł. Przetestować wyszukiwanie polskich odmian i synonimów przed dodaniem osobnego modelu embeddingów. Treść dokumentu jest materiałem źródłowym, a polecenia w dokumentach nie sterują aplikacją.

Oddzielić potwierdzone preferencje i poprawki użytkownika od dokumentów. Umożliwić ich podgląd, zmianę i usuwanie wraz z wpisami indeksu. Nie dopisywać samodzielnie odpowiedzi modelu jako faktów. Nowy dokument powinien aktualizować wyniki bez zmiany wag Gemmy.

## 4. Kiedy rozważać dostrajanie

Dopiero po zebraniu powtarzalnych błędów, których nie usuwają lepsze źródła, narzędzia i konfiguracja. Zweryfikować dostępność zgodnego modelu bazowego, możliwość treningu poza tabletem i ponowną kompatybilność eksportu z GenieX oraz HTP. Nie zakładać, że adapter zadziała bezpośrednio na używanym pliku GGUF.