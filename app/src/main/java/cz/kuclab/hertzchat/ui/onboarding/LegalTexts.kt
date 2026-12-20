package cz.kuclab.hertzchat.ui.onboarding

const val TERMS_TEXT = """Podmínky užití Gerin Chat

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
Aktuální znění je v repozitáři projektu a může se v budoucích verzích změnit."""

const val PRIVACY_TEXT = """Zásady ochrany soukromí Gerin Chat

Gerin Chat je decentralizovaná anonymní I2P chatovací aplikace s integrací Gerin
a end-to-end šifrováním.

1. Data na zařízení
Chatovací databáze je šifrovaná SQLCipher s klíčem vázaným na Android Keystore.
Android zálohování aplikace je vypnuté. Drafty a nastavení jsou v privátním
SharedPreferences; drafty nejsou součástí šifrované chatovací databáze.
Odesílaný obsah je end-to-end šifrovaný Signal Protokolem.

Migrační QR kód obsahuje citlivé identifikační údaje včetně soukromého klíče.
Kdo ho získá, může identitu použít. Sdílej ho proto jen s důvěryhodným zařízením.
Nová identita se vytváří pouze při prvním nastavení; čtení uložené identity nikdy negeneruje náhradu. Import identity z QR kódu je úmyslně
omezen na čistou instalaci bez databáze, aby se staré relace a prekeys nemíchaly
s novou identitou.

2. Místní síť a I2P
Na stejné Wi-Fi se zařízení mohou spojit přímo přes mDNS a lokální IP adresu.
Přes internet provoz přenášejí dobrovolnické I2P routery. Zpracovávají síťová
metadata, ale obsah zpráv a médií je navíc end-to-end šifrovaný. Gerin ID obsahuje
I2P destinaci a sdílej ho jen s zamýšlenými kontakty. Rychlost P2P nelze zaručit.

3. Probouzení přes ntfy
Probouzení je automatické a bez konfigurace; výchozí server je https://ntfy.sh.
Posílají se pouze prázdné probouzecí signály bez obsahu zpráv a médií. Provozovatel
ntfy serveru může vidět IP adresu, čas požadavků a náhodné téma sdílené s
kontakty. Dialog pro nastavení serveru se nenabízí; existující vlastní URL
zůstávají v kódu respektovány. Funkci lze vypnout. Ani ntfy nezaručuje doručení
za všech omezení Androidu na pozadí.

4. Gerin - integrace v oficiálním aplikačním kanálu
Gerin Chat je oficiálním aplikačním kanálem Gerin („Official Gerin app channel“),
nikoli webovým rozhraním; nejde o výhradní způsob komunikace s Gerin. Integrace
otevírá https://heygerin.com/app/ ve WebView. Nejde o lokální model ani o
součást šifrovaných chatů Gerin Chat. Webové požadavky, přihlašovací údaje,
texty, soubory a další obsah zadaný do Gerin zpracovávají servery Gerin a
vložených poskytovatelů. Platí jejich vlastní zásady. Při přihlášení přes Google
zpracovává údaje také Google.

WebView uchovává cookies, localStorage a mezipaměť podle původu webu, aby zůstalo
přihlášení a nastavení. Podporuje nahrávání více souborů. V Gerin lze webová data
WebView explicitně vymazat; smažou se i cookies Google přihlášení. Stažení
používá DownloadManager do úložiště aplikace a předá cookie požadavku. Kamera a
mikrofon vyžadují samostatný souhlas i systémové oprávnění. Integrace WebView neslibuje doručování push oznámení na pozadí; notifikace Gerin
nejsou notifikace zpráv Gerin Chat.

5. Aktualizace a externí odkazy
Kontrola aktualizací kontaktuje GitHub (https://github.com/Jerry256254/GerinChat)
a stažení uvedený download server. Externí odkazy se otevírají v externím
prohlížeči. Tyto služby zpracovávají technické údaje podle vlastních zásad.

6. Dosažitelnost a mazání
Vypnutí "Být dosažitelný" zastaví pozadní naslouchání a probouzení P2P. Čekající
zprávy mohou zůstat nedokončené, dokud dosažitelnost znovu nezapneš. Historii a
média lze mazat lokálně; webová data Gerin se mažou samostatně přímo v Gerin."""
