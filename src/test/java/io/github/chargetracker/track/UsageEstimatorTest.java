package io.github.chargetracker.track;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

class UsageEstimatorTest {
	@Test
	void estimatesFromSteadyUse() {
		UsageEstimator usage = new UsageEstimator();
		for (int i = 0; i <= 10; i++) {
			usage.record(i * 40L, 1);
		}
		// One charge every two seconds.
		assertEquals(OptionalLong.of(240), usage.secondsLeft(120));
	}

	@Test
	void breaksDoNotChangeTheEstimate() {
		UsageEstimator usage = new UsageEstimator();
		for (int i = 0; i <= 10; i++) {
			usage.record(i * 40L + (i > 5 ? 100_000 : 0), 1);
		}
		assertEquals(OptionalLong.of(240), usage.secondsLeft(120));
	}

	@Test
	void ignoresSwappingToASimilarItem() {
		UsageEstimator usage = new UsageEstimator();
		for (int i = 0; i <= 10; i++) {
			usage.record(i * 40L, i == 4 ? 400 : 1);
		}
		assertEquals(OptionalLong.of(240), usage.secondsLeft(120));
	}

	@Test
	void staysQuietWithoutEnoughData() {
		UsageEstimator usage = new UsageEstimator();
		assertEquals(OptionalLong.empty(), usage.secondsLeft(120));
		for (int i = 0; i < 5; i++) {
			usage.record(i * 40L, 1);
		}
		assertEquals(OptionalLong.empty(), usage.secondsLeft(120));
		// Many uses within a moment say little about a normal pace.
		UsageEstimator burst = new UsageEstimator();
		for (int i = 0; i < 20; i++) {
			burst.record(i, 1);
		}
		assertEquals(OptionalLong.empty(), burst.secondsLeft(120));
	}
}
