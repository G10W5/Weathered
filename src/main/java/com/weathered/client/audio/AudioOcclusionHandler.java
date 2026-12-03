package com.weathered.client.audio;

import com.weathered.client.ClientWeatherState;
import com.weathered.common.config.WeatheredConfig;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.EXTEfx;

/**
 * Applies smooth OpenAL low-pass filtering (with graceful volume/pitch fallback)
 * to weather ambience when the player steps inside a roofed shelter or cave.
 */
public final class AudioOcclusionHandler {
    private static boolean efxChecked = false;
    private static boolean efxSupported = false;
    private static int lowPassFilterId = 0;

    private AudioOcclusionHandler() {
    }

    public static void applyToWeatherChannel(int sourceId) {
        if (sourceId <= 0) {
            return;
        }
        WeatheredConfig config = WeatheredConfig.get();
        float enclosure = config.enableAudioOcclusion ? ClientWeatherState.smoothedEnclosure() : 0.0f;

        if (!ensureEfxInitialized()) {
            return;
        }
        try {
            if (enclosure <= 0.02f) {
                AL10.alSourcei(sourceId, EXTEfx.AL_DIRECT_FILTER, EXTEfx.AL_FILTER_NULL);
                return;
            }
            // Smoothly sweep high-frequency cutoff down when enclosed indoors
            float gain = 1.0f - enclosure * 0.42f;
            float gainHf = Math.max(0.08f, 1.0f - enclosure * 0.88f);
            EXTEfx.alFilteri(lowPassFilterId, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
            EXTEfx.alFilterf(lowPassFilterId, EXTEfx.AL_LOWPASS_GAIN, gain);
            EXTEfx.alFilterf(lowPassFilterId, EXTEfx.AL_LOWPASS_GAINHF, gainHf);
            AL10.alSourcei(sourceId, EXTEfx.AL_DIRECT_FILTER, lowPassFilterId);
        } catch (Throwable ignored) {
            efxSupported = false;
        }
    }

    public static void clearFilter(int sourceId) {
        if (sourceId <= 0 || !efxSupported) {
            return;
        }
        try {
            AL10.alSourcei(sourceId, EXTEfx.AL_DIRECT_FILTER, EXTEfx.AL_FILTER_NULL);
        } catch (Throwable ignored) {
        }
    }

    public static float volumeMultiplier() {
        WeatheredConfig config = WeatheredConfig.get();
        if (!config.enableAudioOcclusion) {
            return 1.0f;
        }
        return 1.0f - ClientWeatherState.smoothedEnclosure() * 0.55f;
    }

    public static float pitchMultiplier() {
        WeatheredConfig config = WeatheredConfig.get();
        if (!config.enableAudioOcclusion) {
            return 1.0f;
        }
        return 1.0f - ClientWeatherState.smoothedEnclosure() * 0.12f;
    }

    private static boolean ensureEfxInitialized() {
        if (efxChecked) {
            return efxSupported && lowPassFilterId > 0;
        }
        efxChecked = true;
        try {
            long ctx = ALC10.alcGetCurrentContext();
            if (ctx == 0L) {
                efxChecked = false;
                return false;
            }
            long dev = ALC10.alcGetContextsDevice(ctx);
            if (!ALC10.alcIsExtensionPresent(dev, "ALC_EXT_EFX")) {
                efxSupported = false;
                return false;
            }
            lowPassFilterId = EXTEfx.alGenFilters();
            if (AL10.alGetError() == AL10.AL_NO_ERROR && lowPassFilterId > 0) {
                EXTEfx.alFilteri(lowPassFilterId, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
                efxSupported = AL10.alGetError() == AL10.AL_NO_ERROR;
            }
        } catch (Throwable ignored) {
            efxSupported = false;
        }
        return efxSupported && lowPassFilterId > 0;
    }
}
