Podmínky užití Gerin Chat

1. Povaha aplikace
Gerin Chat je decentralizovaná anonymní I2P chatovací aplikace s integrací Gerin
a koncovým šifrováním. Představuje oficiální aplikační kanál Gerin
(„Official Gerin app channel“), nikoli webové rozhraní; nejde o výhradní ani
jediný možný způsob komunikace s Gerin. Nemá centrální firemní server pro
ukládání nebo čtení zpráv. Spojení probíhá přímo v místní síti nebo přes
veřejnou síť I2P, jejíž dobrovolnické routery přenášejí šifrovaný provoz.
Dostupnost a rychlost sítě nejsou garantované.

2. Identita a účet
Gerin Chat nevyžaduje telefonní číslo ani e-mail. Identita je kryptografický
klíč na zařízení. Nová identita se vytváří pouze při prvním nastavení; čtení uložené identity nikdy negeneruje náhradu. Import identity z QR
kódu je úmyslně omezen na čistou instalaci bez databáze, aby se staré relace a
prekeys nemíchaly s novou identitou. Za zálohu, migraci a ochranu QR kódu
odpovídá uživatel.

3. Odpovědnost za obsah
Uživatel odpovídá za odesílaný obsah a za právo sdílet soubory a média. Autor
neprovozuje centrální moderování P2P konverzací a nemá přístup k jejich
end-to-end šifrovanému obsahu.

4. Gerin a externí služby
Integrace Gerin v oficiálním aplikačním kanálu Gerin Chat otevírá
https://heygerin.com/app/ v Android WebView s localStorage/cookies podle původu
webu, nahráváním souborů a explicitními oprávněními. Obsah, přihlášení,
zpracování dat, nahrané soubory a notifikace se řídí podmínkami provozovatelů
těchto služeb. Totéž platí pro automatické ntfy probouzení bez konfigurace
(výchozí https://ntfy.sh; existující vlastní URL zůstávají respektovány, bez
dialogu pro nastavení serveru), GitHub aktualizace, Google přihlášení a externí
odkazy.

5. Skupinové chaty
Skupina je množina jednotlivých 1:1 šifrovaných spojení. Zpráva se šifruje
a posílá zvlášť každému členovi jeho vlastním klíčem, bez sdíleného skupinového
klíče.

6. Otevřený zdrojový kód
Gerin Chat je open source pod licencí MIT. Externí služby mají vlastní licence
a podmínky.

7. Bezpečnost
Aplikace používá X3DH, Double Ratchet, SQLCipher a Android Keystore, ale žádný
software není absolutně neprolomitelný. Uživatel odpovídá za zabezpečení
zařízení, oprávnění a identifikačních QR kódů.

8. Změny podmínek
Aktuální znění je v repozitáři projektu a může se v budoucích verzích změnit.