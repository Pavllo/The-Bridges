# MineplexBridges

Paper plugin za Minecraft inačicu igre The Bridges. Timovi se pripremaju na svojim otocima, a zatim se između njih izgrade mostovi i počinje borba. Zadnji tim koji preživi pobjeđuje.

## Zahtjevi

- Paper 1.21.11
- Java 21

Dodatni plugini nisu obavezni. Ako su instalirani, koriste se PlaceholderAPI, MiniPlaceholders, Vault, LuckPerms, Citizens i WorldEdit ili FAWE. Svaki se može isključiti pod `integrations` u `config.yml`.

## Instalacija

1. Izgradi plugin naredbom `mvn install`.
2. Kopiraj `bridges-plugin/target/MineplexBridges.jar` u mapu `plugins`.
3. Pokreni server. Arene i predvorje nastaju same.
4. U `plugins/MineplexBridges/config.yml` upiši adresu servera pod `server.address`.

Plugin svakog igrača pri ulasku šalje u predvorje. Na serveru s drugim igrama postavi `server.lobby-on-join: false`.

## Modovi

| Mod | Igrača po timu | Priprema |
| --- | --- | --- |
| `duels` | 1 | 3 min |
| `doubles` | 2 | 5 min |
| `squads` | 4 | 7 min |
| `modern` | 4 | 7 min |
| `void` | 4 | 7 min |
| `classic` | 10 | 10 min |
| `mega` | 15 | 10 min |

Pravila svakog moda su u `modes/<mod>.yml`, a popis mapa svake arene u `arenas/<arena>.yml`.

## Naredbe

Glavna naredba je `/bridges`. Kratice su `/br`, `/most` i `/mostovi`.

### Igrači

| Naredba | Što radi |
| --- | --- |
| `play [mod]` | brzi ulazak u meč |
| `join (arena)` | ulazak u određenu arenu |
| `spectate [arena]` | popis svih igara u tijeku ili gledanje jedne od njih |
| `leave` | izlazak iz arene ili reda |
| `rejoin` | povratak u prekinuti meč |
| `menu`, `kit`, `shop`, `cosmetics` | izbornici |
| `stats [igrač]`, `top [kategorija]`, `balance` | statistika, ljestvice, novčići |
| `quests`, `achievements` | zadaci i postignuća |
| `party invite\|accept\|kick (igrač)`, `party leave`, `party chat (poruka)` | društvo |
| `lang hr\|en`, `settings`, `hub` | jezik, postavke, povratak u predvorje |

U meču chat ide timu. Poruka koja počinje s `!` ide svima u areni.

### Administratori

| Naredba | Dozvola |
| --- | --- |
| `admin`, `status` | `bridges.admin` |
| `reload` | `bridges.admin.reload` |
| `arena (enable\|disable\|reset\|start\|stop\|teleport\|validate\|delete) (arena)` | `bridges.admin.arena` |
| `map (list\|info\|validate\|preview\|generate\|generateall\|export\|paste\|cancel) ...` | `bridges.admin.map` |
| `lobby (setspawn\|setnpc\|generate\|paste) [ime]` | `bridges.admin.map` |
| `start [arena\|mod]`, `dropbridges [arena]` | `bridges.admin.match` |
| `bot (add\|fill\|remove) [broj] [easy\|normal] [arena]` | `bridges.admin.bots` |
| `coins (give\|take\|set) (igrač) (iznos)` | `bridges.admin.economy` |
| `debug ...` | `bridges.admin.debug` |

`bridges.admin.*` daje sve administratorske dozvole. Brisanje i lijepljenje mapa treba potvrditi s `/bridges confirm`.

## Vlastita arena

Za arenu na ugrađenoj mapi dovoljna je naredba `/bridges arena create (ime) (mod) (mapa)`.

Arena se može napraviti i na mapi koja već stoji u svijetu:

1. `/bridges arena create (ime) (mod)`
2. Stani na kutove i upiši `/bridges arena pos1` i `/bridges arena pos2`. Uz WorldEdit je dovoljno označiti područje i upisati `/bridges arena setbounds`.
3. `/bridges arena setlobby` i `/bridges arena setspectator`
4. Za svaki tim: `/bridges arena setspawn (boja) [polumjer]`, `/bridges arena setbridge (boja) start` i `/bridges arena setbridge (boja) end`
5. `/bridges arena setwidth 5`
6. `/bridges arena validate (ime)`, zatim `/bridges arena enable (ime)`

Nakon svakog koraka plugin ispiše što još nedostaje.

## Postavke

Svaka postavka je u samo jednoj datoteci.

| Datoteka | Sadržaj |
| --- | --- |
| `config.yml` | jezik, chat, ponovno spajanje, proxy, integracije |
| `modes/`, `arenas/`, `maps/` | pravila modova, arene, mape |
| `kits.yml`, `abilities.yml`, `loot/` | kitovi, sposobnosti, sadržaj škrinja |
| `rewards.yml`, `economy.yml`, `cosmetics.yml` | nagrade, cijene, ukrasi |
| `quests.yml`, `achievements.yml` | zadaci i postignuća |
| `lobby.yml`, `guis.yml`, `scoreboards.yml` | predvorje, izbornici, bočna ploča |
| `matchmaking.yml`, `performance.yml` | red čekanja, brzina rada |
| `storage.yml` | baza podataka |
| `lang_hr.yml`, `lang_en.yml` | svi tekstovi |

Nakon izmjene upiši `/bridges reload`. Izmjene u `storage.yml` traže ponovno pokretanje servera.

Zadana baza je SQLite. Za MySQL ili MariaDB promijeni `storage.type`. Pristupne podatke možeš dati i varijablama okoline `BRIDGES_DB_HOST`, `BRIDGES_DB_PORT`, `BRIDGES_DB_NAME`, `BRIDGES_DB_USER` i `BRIDGES_DB_PASSWORD`.

## Generator mapa

U pluginu je 20 mapa i 5 predvorja. Generator radi i bez servera:

```
java -jar bridges-generator/target/bridges-generator-1.0.0-cli.jar list
java -jar bridges-generator/target/bridges-generator-1.0.0-cli.jar generate --map desert_ruins --size SMALL
java -jar bridges-generator/target/bridges-generator-1.0.0-cli.jar help
```

## Moduli

| Modul | Sadržaj |
| --- | --- |
| `bridges-api` | sučelje za druge plugine |
| `bridges-core` | pravila igre bez Minecrafta |
| `bridges-storage` | SQLite, MySQL i MariaDB |
| `bridges-platform` | svjetovi i ostalo vezano uz Paper |
| `bridges-generator` | generator mapa |
| `bridges-plugin` | sam plugin |

## Testovi

`mvn install` pokreće sve testove. Testovi za MariaDB se preskaču dok ne postaviš `BRIDGES_TEST_DB_PORT`, `BRIDGES_TEST_DB_USER` i `BRIDGES_TEST_DB_PASSWORD`. Oni brišu i ponovno stvaraju bazu `bridges_test` na lokalnom serveru.
