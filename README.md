# Voice Remove (Fabric, Minecraft 1.21.11)

Say a block name; the mod asks for confirmation and removes matching blocks. Speech recognition is offline (Vosk).

## Test status
| Part | Status |
|---|---|
| Name matching, undo file format, region header reading | 23 checks pass (`run-core-tests.sh`); all 1165 block entries of a 1.21.11 block list resolve by id |
| Fabric mod (commands, removal, undo, Simple Voice Chat link, UI) | **Never compiled or run.** No JAR is included |
| Arabic names from the game's `ar_sa` file | Not tested |
| Other Minecraft versions, Forge, NeoForge | Not provided |

## Get the JAR
**GitHub (nothing to install):** create a repository, upload the contents of this folder including the hidden `.github` folder, open *Actions* > *build*, download `voiceremove-jar`. Use the JAR without `-sources`.
If the upload skips `.github`, create `.github/workflows/build.yml` with *Add file* and paste it in.
If the build fails, copy the error lines from the log so the code can be fixed.

**Or on your PC:** install JDK 21, then run `gradlew.bat build` (Windows) or `./gradlew build`. The JAR is in `build/libs/`.

## Install
1. Install Fabric Loader for Minecraft 1.21.11 and put Fabric API, [Simple Voice Chat](https://modrinth.com/plugin/simple-voice-chat) (Fabric, 1.21.11) and the Voice Remove JAR in `mods/`.
   Set up your microphone in Simple Voice Chat first.
2. Start the game once, then download models from https://alphacephei.com/vosk/models and unzip them:
   - English `vosk-model-small-en-us-0.15` (40 MB) into `config/voiceremove/models/en/`
   - Arabic `vosk-model-ar-mgb2-0.4` (318 MB) into `config/voiceremove/models/ar/`
3. Join a world with cheats allowed (operator level 2 or higher).

## Use
| Key | Action |
|---|---|
| your Simple Voice Chat talk key or voice activation | Speak a command |
| K | Voice commands on/off |
| J | Menu: language, radius, whole world, undo, backup, aliases |
| Y | Confirm removal |

Change keys in *Controls* if they clash with other mods.
Say "undo" / "تراجع" or "cancel" / "إلغاء". Confirmation is always by key or button, never by voice.

Commands (work without the client mod): `/voiceremove request <block> <radius|world>`, `confirm`, `cancel`, `undo`, `backup`.

## Behaviour to know
- Radius is horizontal (a square) and covers the full world height.
- *Whole world* means every already generated chunk of the **current dimension**. Unexplored terrain is not affected.
- Removal does not update neighbours: sand above stays floating and water does not flow until something updates it.
- Removing water or lava leaves waterlogged blocks as they are.
- Undo restores blocks and block data (chest contents, sign text) into positions that are still empty. Each undo reverses one removal, newest first.
- Undo files are in `<world>/voiceremove/journals`. Whole-world mode also copies each region file to `<world>/voiceremove/backups` before changing it. Make your own full world copy before large jobs.
- Spawn protection and protections hooked into Fabric's block-break event are respected. Claim mods that use other hooks may **not** be.
- A job stops if the player who started it leaves.
- The mod only hears what Simple Voice Chat transmits: if you are muted there, nothing is recognised. Other players in voice range still hear you. Recognition itself is offline.
- Simple Voice Chat must be connected, so the server needs it too.
- Arabic text on the HUD may display in the wrong order when the game language is not Arabic.

## Multiplayer and Aternos
The server needs Voice Remove, Fabric API and Simple Voice Chat. Each player who wants voice control installs the same three, plus a speech model. Simple Voice Chat needs its own UDP port on the server; see its setup guide. A client-only install cannot remove blocks on a server.
On Aternos: choose Fabric 1.21.11, add Fabric API and upload the JAR under mods (check that your plan allows uploading your own mod file), then make yourself operator.

## First test
Use a new creative world: place a few stone blocks, set radius 8, say "stone", press Y, then say "undo". Also test a chest with items before using the mod on a world you care about.
