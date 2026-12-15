package com.conasg.modernwarfare.core.comms;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RadioDspTest {

    private static short[] sineWave(double freqHz, int samples, double amplitude) {
        short[] buf = new short[samples];
        for (int i = 0; i < samples; i++) {
            buf[i] = (short) Math.round(Math.sin(2.0 * Math.PI * freqHz * i / RadioDsp.DEFAULT_SAMPLE_RATE)
                    * amplitude * 32767.0);
        }
        return buf;
    }

    private static double rms(short[] buf) {
        double sum = 0.0;
        for (short s : buf) {
            double v = s / 32768.0;
            sum += v * v;
        }
        return Math.sqrt(sum / buf.length);
    }

    @Test
    void bandpassPassesVoiceAndRejectsLowHumAndHighHiss() {
        short[] lowHum = sineWave(60.0, 4800, 0.5);
        short[] midVoice = sineWave(1000.0, 4800, 0.5);
        short[] highHiss = sineWave(10_000.0, 4800, 0.5);

        new RadioDsp.Session().processFrame(lowHum, 1.0, false);
        new RadioDsp.Session().processFrame(midVoice, 1.0, false);
        new RadioDsp.Session().processFrame(highHiss, 1.0, false);

        double midRms = rms(midVoice);
        double lowRms = rms(lowHum);
        double highRms = rms(highHiss);

        assertTrue(midRms > 0.35, "1 kHz voice must pass strongly, got " + midRms);
        assertTrue(lowRms < midRms * 0.15, "60 Hz hum should be heavily attenuated, got " + lowRms);
        assertTrue(highRms < midRms * 0.15, "10 kHz hiss should be heavily attenuated, got " + highRms);
    }

    @Test
    void squelchCutsOffDeadSignalAndJammerRaisesNoiseFloor() {
        RadioDsp.Session session = new RadioDsp.Session();
        short[] silence = new short[960];
        session.processFrame(silence, 0.02, false);
        assertEquals(0.0, rms(silence), 1e-6, "Dead signal should stay cleanly silenced by squelch");

        short[] cleanSilence = new short[960];
        new RadioDsp.Session().processFrame(cleanSilence, 0.98, false);
        short[] jammedSilence = new short[960];
        new RadioDsp.Session().processFrame(jammedSilence, 0.25, true);
        assertTrue(rms(jammedSilence) > rms(cleanSilence) * 5.0,
                "Active EW jamming should clearly inject noise & jammer tone");

        assertTrue(rms(RadioDsp.generatePttClick(48_000)) > 0.05);
        assertTrue(rms(RadioDsp.generateSquelchTail(48_000)) > 0.03);
    }

    @Test
    void radioChannelDualWatchAndCycling() {
        RadioChannel ch = RadioChannel.DEFAULT;
        assertTrue(ch.receives(1));
        assertFalse(ch.receives(2));

        RadioChannel ch2 = ch.nextChannel();
        assertEquals(2, ch2.activeChannel());
        RadioChannel guard = ch2.toggleGuard();
        assertTrue(guard.receives(2));
        assertTrue(guard.receives(1), "Guard watch should monitor CH 1 CMD while on CH 2");
        assertFalse(guard.receives(3));

        // Power off disables reception; volume scales gain cleanly
        RadioChannel off = guard.togglePower();
        assertFalse(off.poweredOn());
        assertFalse(off.receives(2));
        assertEquals(0.0, off.volumeGain(), 1e-6);

        RadioChannel quiet = guard.adjustVolume(-50);
        assertEquals(30, quiet.volumePercent());
        assertEquals(0.30, quiet.volumeGain(), 1e-6);
    }

    @Test
    void multiTapKeypadCyclesLettersAndAcceptsDirectKeyboardInput() {
        MultiTapKeypad kp = new MultiTapKeypad(40);
        // Tap '2' twice quickly -> 'B', wait >1s, tap '2' once -> 'A', tap '0' -> space
        kp.pressDigit(2, 1000L);
        assertEquals("A", kp.text());
        kp.pressDigit(2, 1200L);
        assertEquals("B", kp.text());
        kp.pressDigit(2, 2500L);
        assertEquals("BA", kp.text());
        kp.pressDigit(0, 2600L);
        kp.typeChar('o');
        kp.typeChar('k');
        assertEquals("BA ok", kp.text());
        kp.backspace();
        assertEquals("BA o", kp.text());
    }
}
