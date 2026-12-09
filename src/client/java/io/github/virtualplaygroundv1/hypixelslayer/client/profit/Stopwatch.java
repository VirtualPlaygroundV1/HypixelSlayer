/*
 * Portiert aus SkyHanni (at.hannibal2.skyhanni.utils.Stopwatch), https://github.com/hannibal2/SkyHanni
 * Original code: SkyHanni (https://github.com/SkyHanniStudios/SkyHanni), (c) the SkyHanni contributors, LGPL-2.1.
 * Translated from Kotlin to Java and modified for Hypixel Slayer (2026). This file is licensed under LGPL-2.1.
 */
package io.github.virtualplaygroundv1.hypixelslayer.client.profit;

/** Stoppuhr für die Uptime eines Trackers. Zeiten in Millisekunden. */
public final class Stopwatch {
	private long duration;
	private boolean paused = true;
	/** Startzeit der laufenden Runde (System.currentTimeMillis), -1 = keine. */
	private long startTime = -1;

	public Stopwatch() {
		this(0);
	}

	public Stopwatch(long duration) {
		this.duration = duration;
	}

	public void start(boolean lapIfStarted) {
		if (!paused) {
			if (lapIfStarted) lap();
			return;
		}
		paused = false;
		startTime = now();
	}

	public long pause() {
		if (paused) return 0;
		paused = true;
		long passed = now() - startTime;
		if (startTime != -1) duration += passed;
		startTime = -1;
		return passed;
	}

	/** Gegen AFK: bei jeder Aktivität aufrufen. */
	public void lap() {
		if (paused) return;
		duration += now() - startTime;
		startTime = now();
	}

	/** Zeit seit der letzten Aktivität, -1 wenn pausiert. */
	public long getLapTime() {
		if (paused) return -1;
		return now() - startTime;
	}

	public long getDuration() {
		if (paused) return duration;
		return duration + (now() - startTime);
	}

	public boolean isPaused() {
		return paused;
	}

	public void reset() {
		duration = 0;
		paused = true;
		startTime = -1;
	}

	private static long now() {
		return System.currentTimeMillis();
	}
}
