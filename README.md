# SF_JustEnoughGuide

**SF_JustEnoughGuide** is the maintained English-facing JustEnoughGuide fork for Slimefun Legacy.

It keeps the familiar JEG experience while integrating the hardened guide, diagnostics, recipe browsing, bookmark migration, and safe machine-input work developed for Slimefun Legacy.

## Download

Use the latest GitHub release from this repository.

[Version 2.1.81](docs/releases/2.1.81.md) fills dispenser recipes with the actual ingredients from your inventory, including fresh ValhallaMMO tools recognized by Slimefun Legacy. Download the following JAR.

```
SF_JustEnoughGuide2.1.81.jar
```

Check GitHub Releases for publication status; a source branch or CI artifact is not an official release. The canonical raw release JAR uses the same filename as the maintained Slimefun addon bundle. See the [2.1.76 release notes](docs/releases/2.1.76.md) for the first-join guide ownership fix.

## Requirements

- Slimefun
- Java 21 or newer at runtime (builds use JDK 25 while emitting Java 21 bytecode)

**GuizhanLibPlugin is not required.**

On Slimefun Legacy, the addon uses the supported guide registration API when available. Older/upstream Slimefun builds retain a compatibility fallback.

## Highlights

- Enhanced Slimefun survival and cheat guides
- Real-time and indexed search
- Bookmarks
- Recipe completion and large recipe support
- Custom guide layouts
- Core Slimefun categories first, followed by addon categories alphabetically
- Slimefun item ID display
- Addon integrations
- English EMC labels for FinalTECH/FinalTech and EMC Tech integrations
- Admin-only **Slimefun Recovery Center** entry in both survival and `/sf cheat` Settings & Info, hidden from normal players
- `/sf tick top` shortcut in Settings & Info for quick ticker profiling
- Slimefun Legacy machine recipe provider support
- Safe machine-input fill delegation to Slimefun Legacy
- Migration from the former Slimefun Legacy native Enhanced Guide

## Slimefun Legacy integration

When used with Slimefun Legacy, JEG can expose:

- Recovery Center access to Doctor status, compatibility, dependency, runtime, integration, guided resource-pack recovery, item texture repair, upgrade, and scan tools
- machine recipes registered through Slimefun Legacy's provider API
- safe machine-input filling through Slimefun Legacy's transaction, protection, region-thread, and rollback checks

Slimefun Legacy keeps those safety services in core even when its former native Enhanced Guide UI is disabled.

Slimefun core also owns `guide.receive-on-first-join`. JEG keeps core's join and right-click listeners registered and supplies no second first-join giveaway. Core's existing world, first-join and inventory rules continue to apply.

## Using the Recipe Completion Guide in a dispenser

Open a dispenser and click the Recipe Completion Guide in your inventory. Select the recipe to fill the missing slots. A bulk request fills as many complete sets as fit, up to 64. A pickaxe or filled bucket limits the grid to one set. Activate the machine yourself after checking its inputs.

For the SimpleMaterialGenerators Cobblestone Generator, put the dispenser below a crafting table. The top and bottom rows each need three smooth stone blocks. The middle row takes a lava bucket, a fresh iron pickaxe and a water bucket in that order. When Slimefun Legacy recognizes a freshly crafted ValhallaMMO pickaxe, the guide moves that exact tool. It prefers a matching plain pickaxe if both are available.

This dispenser action uses your inventory and offhand. It leaves armor, nearby containers, backpacks and storage networks alone. Clear incompatible items or supply missing ingredients before retrying. The separate machine input buttons continue to use their existing providers.

## Migration

On a fresh JEG install, compatible settings can be imported from:

```
plugins/Slimefun/enhanced-guide.yml
```

Existing Slimefun Legacy guide bookmarks are imported from:

```
plugins/Slimefun/guide-bookmarks.yml
```

Existing JEG configuration is not overwritten.

## Configuration

The generated `config.yml` is English-facing by default. Pinyin search is disabled by default in this maintained build but can still be enabled by server owners who need it. Since 2.1.73, its libraries and the shared-character dictionaries are included in the plugin JAR, so starting the guide and enabling Pinyin search do not require a runtime Maven download. The existing public Pinyin API and dictionary contents are preserved.

The build checks the packaged search runtime in an isolated JVM with HTTP(S) acquisition refused. The [native startup regression](.github/workflows/pinyin-startup-runtime.yml) also requires the published 2.1.72 JAR to reproduce the original download failure, then verifies the candidate with Pinyin disabled and enabled on Paper 1.21.11, 26.2 and 26.3. Every candidate boot checks both owned guide modes, original dictionary bytes, initialized search caches and an empty runtime library cache. Paper 1.21.11 and 26.2 additionally exercise actual guide queries with a connected test player. The 26.3 milestone lane verifies native cache and public search API behavior; it does not claim connected-player coverage because the pinned client has no protocol-777 codec. Automatic publication waits for the build, offline-profile listener, offline-profile runtime and Pinyin startup workflows to pass at the exact master commit.

The default guide title is **Slimefun Legacy Guide**. The `custom-format` section controls guide layouts. Legacy-specific markers include:

- `D` — optional Slimefun Recovery/Doctor shortcut (admin-only when Legacy is present)
- `U` — Slimefun Recovery Center (OP/admin only; internally named `RECOVERY_CENTER`, with the old placeholder alias retained for compatibility)
- `Q` — Slimefun Legacy Tick Top
- `M` — Slimefun Legacy machine recipes

## Compatibility target

This maintained fork is intended for the Slimefun Legacy compatibility range:

- Minecraft 1.21.11
- Minecraft 26.1.x
- Minecraft 26.2
- Minecraft 26.3

Paper and Purpur are the primary server targets. Folia and Leaf are secondary compatibility targets.

## Upstream

This project is based on JustEnoughGuide by balugaq and remains licensed under GPL-3.0.

Upstream project: `balugaq/JustEnoughGuide`

Maintained Legacy fork: `wickidcow/SF_JustEnoughGuide`

## License

GNU General Public License v3.0.
