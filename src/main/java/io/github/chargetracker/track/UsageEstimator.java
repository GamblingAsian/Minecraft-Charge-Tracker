package io.github.chargetracker.track;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.OptionalLong;

/**
 * Estimates how long charges last from how fast they were used recently.
 *
 * <p>Breaks are left out, so the result means "minutes of continued use" and does not jump when the
 * player stops for a moment. Has no Minecraft dependencies.
 */
final class UsageEstimator {
	private static final int MAX_USES = 60;
	/** Longer gaps between two uses are breaks. */
	private static final long BREAK_TICKS = 10 * 20;
	/** A drop this many times larger than usual means the item was swapped for a similar one, not used. */
	private static final long MAX_USE_FACTOR = 5;
	private static final int MIN_INTERVALS = 5;
	private static final long MIN_ACTIVE_TICKS = 10 * 20;

	private final Deque<Use> uses = new ArrayDeque<>();

	private record Use(long tick, long charges) {
	}

	void record(long tick, long charges) {
		uses.addLast(new Use(tick, charges));
		if (uses.size() > MAX_USES) {
			uses.removeFirst();
		}
	}

	/** Seconds of use left, or empty while there is too little data for an honest answer. */
	OptionalLong secondsLeft(long charges) {
		if (uses.isEmpty()) {
			return OptionalLong.empty();
		}
		long[] sizes = uses.stream().mapToLong(Use::charges).sorted().toArray();
		long largest = sizes[sizes.length / 2] * MAX_USE_FACTOR;

		long used = 0;
		long activeTicks = 0;
		int intervals = 0;
		Iterator<Use> iterator = uses.iterator();
		Use previous = iterator.next();
		while (iterator.hasNext()) {
			Use use = iterator.next();
			long gap = use.tick() - previous.tick();
			if (gap <= BREAK_TICKS && use.charges() <= largest) {
				used += use.charges();
				activeTicks += gap;
				intervals++;
			}
			previous = use;
		}
		if (intervals < MIN_INTERVALS || activeTicks < MIN_ACTIVE_TICKS) {
			return OptionalLong.empty();
		}
		return OptionalLong.of(Math.round((double) charges * activeTicks / used / 20.0));
	}
}
