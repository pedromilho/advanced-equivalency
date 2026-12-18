# Advanced Equivalency

An independent alchemy mod for **Hytale 0.8.3**, inspired by [Equivalent Exchange 2](https://www.minecraftforum.net/forums/mapping-and-modding-java-edition/minecraft-mods/1282288-1-2-5-equivalent-exchange-2-v1-4-6-7).

- The **Transmutation Table** converts items into EMC and spends it to recreate learned items.
- The **Transmutation Tablet** opens the same interface anywhere. Craft it at an Alchemist's Workbench Tier 2, then hold it and right-click to use your shared EMC balance and learned items.
- The **Alchemical Chest** holds up to 104 stacks.
- The **Energy Condenser** uses the EMC from deposited items to copy a chosen item. It comes in two tiers.
- The **Philosopher's Stone** is used to craft the Transmutation Table.

Find the recipes in the **Advanced Equivalency** tab of the Alchemist's Workbench.

Use `/advancedequivalency` or `/aee` to edit item EMC values. The world owner and players with the `advancedequivalency.config` permission can save changes. Grant `advancedequivalency.readonly` for read-only access.
The world owner and players with both editor access and `advancedequivalency.permissions` can grant Modify or Read-only access from **Player Permissions**.

Tooltips show the EMC per item and add **Stack EMC** for stacks of two or more items with an EMC value. Other server mods can query the configured values on the `Pedro:Advanced Equivalency` plugin with `getItemEmc(String itemId)` and `getStackEmc(String itemId, long quantity)`.

## Build and install

With JDK 25 on your PATH and the `HytaleServer.jar` from Hytale 0.8.3, run this command in PowerShell.

```powershell
.\build.ps1 -ServerJar 'path\to\HytaleServer.jar'
```

Copy `dist/AdvancedEquivalency-1.1.1.jar` to `UserData/Mods/` and enable the mod in your world's settings. For a dedicated server, put the JAR in `mods/` and restart the server.

When upgrading from a previous build, remove the old JAR before launching. The mod imports existing EMC and permission command settings and migrates permission keys in Hytale's built-in provider. If you use a third-party permission provider, update its keys to the names above.
