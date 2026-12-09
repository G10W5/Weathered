# Weathered

A multi-loader atmospheric weather & volumetric cloud overhaul mod for **Minecraft 26.1.2, 26.2, 26.3, and 26.4** (**Fabric** & **NeoForge**).

## Features

- **16 Dimensional Weather Types**
  - **Overworld**: Clear, Drizzle, Downpour, Hailstorm, Blizzard, Sandstorm, Gale, Dense Fog / Mist
  - **The Nether**: Ashfall, Pyroclastic Squall, Soul Gale, Brimstone Haze
  - **The End**: Abyssal Upwelling, Void Updraft, Ender Storm, Cosmic Aurora
- **Volumetric Cloud Overhaul**: Replaces vanilla clouds with multi-layered, world-locked volumetric clouds and smooth weather crossfades.
- **3D Atmospheric Weather Rendering**: World-locked scrolling weather sheets, strict roof/wall/cavern occlusion, thick volumetric fog, and Iris shaderpack compatibility.
- **Localized Weather Fronts**: Regional weather cells that drift naturally across biomes with smooth transitions.
- **Acoustics & Gameplay**: Roof/shelter audio occlusion, wind physics, Barometer, Weather Vane, Wind Chimes (Copper, Iron, Amethyst), and Storm Goggles.
- **In-Game Configuration & Commands**: `/weathered spawn`, `/weathered clear`, `/weathered status`, and client config screen.

## Building

Requires **JDK 25**.

```bash
./gradlew buildUniversalJars
```

This builds all eight Stonecutter targets (`26.1.2`, `26.2`, `26.3`, `26.4` for both Fabric and NeoForge) and outputs universal JARs to `build/libs/`:

- `weathered-1.0.0-universal.jar` (Fabric + NeoForge)
- `weathered-1.0.0-fabric-universal.jar` (Fabric)
- `weathered-1.0.0-neoforge-universal.jar` (NeoForge)

## License

Licensed under the [MIT License](LICENSE).
