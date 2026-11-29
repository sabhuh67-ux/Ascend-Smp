# ASCEND SMP  (Paper 26.3, Java 25)

## Build
Requires JDK 25 and Maven 3.9+ with internet access (to fetch paper-api from repo.papermc.io).

    mvn clean package

Output: `target/AscendSMP-1.0.0.jar`  ->  drop into your server's `plugins/` folder.

## Aternos
Use Paper 26.3, upload the jar via the Files/Plugins tab, start the server.
Config files are generated in `plugins/AscendSMP/`.

## Using it
- Right-click the Origin Core: use ability.  Shift+Right-click: cycle ability.
- Shift+F or `/ascend menu`: Progression Menu.   `/ascend hud`: toggle sidebar.
- Admin: /ascend reload | givecore | setorigin | essence | evolution | unlock | reset | stats | debug | setlocation <id> | setaltar

## Eclipse setup (admin, once)
1. Stand at 5 places and run `/ascend setlocation <id>` (ids are pre-listed in eclipse.yml; tab-complete them).
2. Look at the altar block and run `/ascend setaltar`.
Until set, discovery/altar cannot progress. `/ascend debug` shows how many are configured.

## Backups / recovery
Automatic SQLite backups: `plugins/AscendSMP/backups/` (config.yml -> storage.backup).
To restore: stop the server, replace `data.db` with a backup copy (delete data.db-wal / data.db-shm), start.

## Get the jar without installing anything (GitHub)
1. Create a free GitHub account and a new repository (private is fine).
2. Upload the CONTENTS of this folder (pom.xml, src/, .github/, README.md) to the repository.
   (Make sure the hidden `.github` folder is included.)
3. Open the repository's **Actions** tab -> "Build ASCEND SMP" -> wait ~1-2 minutes for the green check.
4. Open the finished run -> **Artifacts** -> download `AscendSMP-jar` (a zip containing the .jar).
5. Put the .jar in your server's plugins folder.
If the run shows a red X, open it, copy the error text, and send it to me.
