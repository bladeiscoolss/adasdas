# AutoMine (Minecraft 26.3, Fabric, singleplayer only)

Press J to start, J again to stop. It walks around and mines stone, cobblestone and coal ore.
It switches off on any multiplayer server.

## Build
Needs JDK 25 and Gradle 9.8: run `gradle build`. The jar lands in `build/libs/`.

No tools installed? Upload this folder to a new GitHub repository (keep the `.github` folder),
open Actions, run "build", and download `automine-jar`. Unzip it to get the jar.

## Install in OneClient
Use a Minecraft 26.3 Fabric profile. Add the AutoMine jar and Fabric API to its mods.

## In game
- Hold a pickaxe.
- Options > Controls: Attack must be set to Hold, not Toggle.
- Keep the game window focused with no menu open.
- It stops if you take damage or the tool is nearly broken.
- It never mines below foot level or next to water or lava.
