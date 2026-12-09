package com.weathered.client.gui;

import com.weathered.common.config.WeatheredConfig;
import com.weathered.common.platform.Services;
import com.weathered.common.weather.WeatherType;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * In-game configuration screen for Weathered covering shader cloud modes, visuals, audio,
 * per-weather toggles, and gameplay hazards.
 */
public class WeatheredConfigScreen extends Screen {
    private enum Tab {
        GENERAL("General & Shaders"),
        VISUALS_AUDIO("Visuals & Audio"),
        WEATHER_TYPES("Weather Types"),
        GAMEPLAY("Gameplay & Physics");

        final String label;
        Tab(String label) { this.label = label; }
    }

    private final Screen parent;
    private Tab activeTab = Tab.GENERAL;
    private int weatherPage = 0;

    public WeatheredConfigScreen(Screen parent) {
        super(Component.literal("Weathered Configuration"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        this.clearWidgets();
        WeatheredConfig cfg = WeatheredConfig.get();

        // Top tab bar
        Tab[] tabs = Tab.values();
        int tabW = 112;
        int totalTabW = tabs.length * tabW + (tabs.length - 1) * 4;
        int startX = (this.width - totalTabW) / 2;
        for (int i = 0; i < tabs.length; i++) {
            Tab tab = tabs[i];
            String label = (tab == activeTab ? "> " : "") + tab.label;
            Button btn = Button.builder(Component.literal(label), b -> {
                        this.activeTab = tab;
                        this.init();
                    })
                    .bounds(startX + i * (tabW + 4), 26, tabW, 20)
                    .build();
            btn.active = tab != activeTab;
            this.addRenderableWidget(btn);
        }

        int colW = 210;
        int leftX = this.width / 2 - colW - 6;
        int rightX = this.width / 2 + 6;
        int yStart = 58;
        int stepY = 24;

        switch (activeTab) {
            case GENERAL -> {
                addToggle(leftX, yStart, colW, "Mod Enabled", () -> cfg.enabled, v -> cfg.enabled = v);
                addToggle(rightX, yStart, colW, "Pure Visuals Mode (No Hazards)", () -> cfg.pureVisualsMode, v -> cfg.pureVisualsMode = v);

                addToggle(leftX, yStart + stepY, colW, "Override Vanilla Global Weather", () -> cfg.overrideVanillaGlobalWeather, v -> cfg.overrideVanillaGlobalWeather = v);
                this.addRenderableWidget(Button.builder(
                                Component.literal("Cloud Mode: " + cfg.cloudMode.name()),
                                b -> {
                                    cfg.cloudMode = cfg.cloudMode.next();
                                    b.setMessage(Component.literal("Cloud Mode: " + cfg.cloudMode.name()));
                                })
                        .bounds(rightX, yStart + stepY, colW, 20)
                        .build());

                addToggle(leftX, yStart + stepY * 2, colW, "Overworld Weather", () -> cfg.enableOverworldWeather, v -> cfg.enableOverworldWeather = v);
                addToggle(rightX, yStart + stepY * 2, colW, "Nether Weather", () -> cfg.enableNetherWeather, v -> cfg.enableNetherWeather = v);
                addToggle(leftX, yStart + stepY * 3, colW, "The End Weather", () -> cfg.enableEndWeather, v -> cfg.enableEndWeather = v);
                addToggle(rightX, yStart + stepY * 3, colW, "Remove Vanilla Clouds", () -> cfg.removeVanillaClouds, v -> cfg.removeVanillaClouds = v);

                addFloatSlider(leftX, yStart + stepY * 4, colW, "Front Frequency", 0.25f, 2.0f,
                        () -> cfg.frontFrequency, v -> cfg.frontFrequency = v);
                addIntSlider(rightX, yStart + stepY * 4, colW, "Max Fronts / Dim", 1, 16,
                        () -> cfg.maxCellsPerDimension, v -> cfg.maxCellsPerDimension = v);
            }
            case VISUALS_AUDIO -> {
                addFloatSlider(leftX, yStart, colW, "Cloud Density", 0.0f, 2.0f,
                        () -> cfg.cloudDensity, v -> cfg.cloudDensity = v);
                addFloatSlider(rightX, yStart, colW, "Particle Density", 0.0f, 2.0f,
                        () -> cfg.particleDensity, v -> cfg.particleDensity = v);

                addFloatSlider(leftX, yStart + stepY, colW, "Fog Intensity", 0.0f, 1.5f,
                        () -> cfg.fogIntensity, v -> cfg.fogIntensity = v);
                addFloatSlider(rightX, yStart + stepY, colW, "Ambient Volume", 0.0f, 1.5f,
                        () -> cfg.ambientVolume, v -> cfg.ambientVolume = v);

                addToggle(leftX, yStart + stepY * 2, colW, "Shelter Audio Muffling", () -> cfg.enableAudioOcclusion, v -> cfg.enableAudioOcclusion = v);
                addToggle(rightX, yStart + stepY * 2, colW, "Surface Rain Audio", () -> cfg.enableSurfaceRainAudio, v -> cfg.enableSurfaceRainAudio = v);

                String[] qualityNames = {"LOW", "MEDIUM", "HIGH"};
                this.addRenderableWidget(Button.builder(
                                Component.literal("Cloud Quality: " + qualityNames[Math.max(0, Math.min(2, cfg.volumetricCloudQuality))]),
                                b -> {
                                    cfg.volumetricCloudQuality = (cfg.volumetricCloudQuality + 1) % 3;
                                    b.setMessage(Component.literal("Cloud Quality: " + qualityNames[cfg.volumetricCloudQuality]));
                                })
                        .bounds(leftX, yStart + stepY * 3, colW, 20)
                        .build());
                addToggle(rightX, yStart + stepY * 3, colW, "Cloud Sheet Lightning", () -> cfg.enableCloudLightningFlashes, v -> cfg.enableCloudLightningFlashes = v);
            }
            case WEATHER_TYPES -> {
                List<WeatherType> types = new ArrayList<>();
                for (WeatherType t : WeatherType.values()) {
                    if (t != WeatherType.CLEAR) {
                        types.add(t);
                    }
                }
                int perPage = 10;
                int totalPages = Math.max(1, (int) Math.ceil(types.size() / (double) perPage));
                weatherPage = Math.max(0, Math.min(totalPages - 1, weatherPage));
                int from = weatherPage * perPage;
                int to = Math.min(types.size(), from + perPage);
                for (int i = from; i < to; i++) {
                    WeatherType t = types.get(i);
                    int idx = i - from;
                    int x = (idx % 2 == 0) ? leftX : rightX;
                    int y = yStart + (idx / 2) * stepY;
                    addToggle(x, y, colW, t.displayName(),
                            () -> cfg.isWeatherEnabled(t),
                            v -> cfg.setWeatherEnabled(t, v));
                }
                Button prevBtn = Button.builder(Component.literal("< Prev"), b -> {
                    weatherPage = Math.max(0, weatherPage - 1);
                    this.init();
                }).bounds(this.width / 2 - 90, yStart + stepY * 5 + 4, 80, 20).build();
                prevBtn.active = weatherPage > 0;
                this.addRenderableWidget(prevBtn);

                Button nextBtn = Button.builder(Component.literal("Next >"), b -> {
                    weatherPage = Math.min(totalPages - 1, weatherPage + 1);
                    this.init();
                }).bounds(this.width / 2 + 10, yStart + stepY * 5 + 4, 80, 20).build();
                nextBtn.active = weatherPage < totalPages - 1;
                this.addRenderableWidget(nextBtn);
            }
            case GAMEPLAY -> {
                addToggle(leftX, yStart, colW, "Blizzard Freezing", () -> cfg.blizzardFreezing, v -> cfg.blizzardFreezing = v);
                addToggle(rightX, yStart, colW, "Hail Chip Damage", () -> cfg.hailDamage, v -> cfg.hailDamage = v);

                addToggle(leftX, yStart + stepY, colW, "Hail Temporary Slush", () -> cfg.hailSlushLayers, v -> cfg.hailSlushLayers = v);
                addToggle(rightX, yStart + stepY, colW, "Sandstorm Wind Push", () -> cfg.sandstormWindPush, v -> cfg.sandstormWindPush = v);

                addToggle(leftX, yStart + stepY * 2, colW, "Pyroclastic Ignition", () -> cfg.pyroclasticIgnition, v -> cfg.pyroclasticIgnition = v);
                addToggle(rightX, yStart + stepY * 2, colW, "Soul Gale Push", () -> cfg.soulGalePush, v -> cfg.soulGalePush = v);

                addToggle(leftX, yStart + stepY * 3, colW, "Elytra Wind Physics", () -> cfg.elytraWindPhysics, v -> cfg.elytraWindPhysics = v);
                addToggle(rightX, yStart + stepY * 3, colW, "Boat Tailwind Physics", () -> cfg.boatWindPhysics, v -> cfg.boatWindPhysics = v);

                addToggle(leftX, yStart + stepY * 4, colW, "Arrow Wind Deflection", () -> cfg.arrowWindDeflection, v -> cfg.arrowWindDeflection = v);
                addToggle(rightX, yStart + stepY * 4, colW, "Dense Fog Mob Stealth", () -> cfg.fogMobStealth, v -> cfg.fogMobStealth = v);

                addToggle(leftX, yStart + stepY * 5, colW, "Abyssal Thermal Lift", () -> cfg.abyssalThermalLift, v -> cfg.abyssalThermalLift = v);
                addToggle(rightX, yStart + stepY * 5, colW, "Ender Pearl Boost / Shear", () -> cfg.enderPearlRangeBoost, v -> {
                    cfg.enderPearlRangeBoost = v;
                    cfg.voidGravityShear = v;
                });
            }
        }

        // Bottom bar
        int bottomY = this.height - 28;
        this.addRenderableWidget(Button.builder(Component.literal("Reset Defaults"), b -> {
            cfg.resetDefaults();
            this.init();
        }).bounds(this.width / 2 - 154, bottomY, 140, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("Save & Done"), b -> this.onClose())
                .bounds(this.width / 2 + 14, bottomY, 140, 20)
                .build());
    }

    private void addToggle(int x, int y, int w, String label, Supplier<Boolean> getter, Consumer<Boolean> setter) {
        this.addRenderableWidget(Button.builder(
                        Component.literal(label + ": " + (getter.get() ? "ON" : "OFF")),
                        b -> {
                            boolean next = !getter.get();
                            setter.accept(next);
                            b.setMessage(Component.literal(label + ": " + (next ? "ON" : "OFF")));
                        })
                .bounds(x, y, w, 20)
                .build());
    }

    private void addFloatSlider(int x, int y, int w, String label, float min, float max, Supplier<Float> getter, Consumer<Float> setter) {
        double norm = Math.max(0.0, Math.min(1.0, (getter.get() - min) / (max - min)));
        this.addRenderableWidget(new AbstractSliderButton(x, y, w, 20, Component.empty(), norm) {
            {
                updateMessage();
            }

            @Override
            protected void updateMessage() {
                float val = min + (float) this.value * (max - min);
                setMessage(Component.literal(String.format(Locale.ROOT, "%s: %.2f", label, val)));
            }

            @Override
            protected void applyValue() {
                float val = min + (float) this.value * (max - min);
                setter.accept(val);
            }
        });
    }

    private void addIntSlider(int x, int y, int w, String label, int min, int max, Supplier<Integer> getter, Consumer<Integer> setter) {
        double norm = Math.max(0.0, Math.min(1.0, (double) (getter.get() - min) / (max - min)));
        this.addRenderableWidget(new AbstractSliderButton(x, y, w, 20, Component.empty(), norm) {
            {
                updateMessage();
            }

            @Override
            protected void updateMessage() {
                int val = min + (int) Math.round(this.value * (max - min));
                setMessage(Component.literal(label + ": " + val));
            }

            @Override
            protected void applyValue() {
                int val = min + (int) Math.round(this.value * (max - min));
                setter.accept(val);
            }
        });
    }

    @Override
    public void extractTransparentBackground(GuiGraphicsExtractor graphics) {
        drawBackdropAndTitle(graphics);
    }

    @Override
    protected void extractMenuBackground(GuiGraphicsExtractor graphics) {
        drawBackdropAndTitle(graphics);
    }

    private void drawBackdropAndTitle(GuiGraphicsExtractor graphics) {
        graphics.fill(0, 0, this.width, this.height, 0xC0101622);
        graphics.centeredText(this.font, this.title, this.width / 2, 10, 0xFFFFFFFF);
    }

    @Override
    public void onClose() {
        WeatheredConfig.get().sanitize();
        if (Services.isInitialized()) {
            WeatheredConfig.save(Services.platform().getConfigDir());
        }
        if (this.minecraft != null) {
            this.minecraft.setScreenAndShow(this.parent);
        }
    }
}
