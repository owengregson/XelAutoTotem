package me.vexmc.xelautototem.kernel.mouse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import me.vexmc.xelautototem.kernel.config.Choices.MouseStyle;
import me.vexmc.xelautototem.kernel.config.Choices.UserInput;
import me.vexmc.xelautototem.kernel.util.Rect;
import me.vexmc.xelautototem.kernel.util.Rng;
import me.vexmc.xelautototem.kernel.util.Vec2;

class MousePlannerTest {
	private static final MouseProfile HUMAN = new MouseProfile(MouseStyle.HUMAN, 1.0, 1.0, 1.0, 0.18, 0.55);
	private static final Rect SLOT = new Rect(800, 500, 32, 32);
	private static final Vec2 CENTRE_OF_WINDOW = new Vec2(640, 360);

	private static MousePath plan(MouseProfile profile, long seed) {
		return MousePlanner.plan(CENTRE_OF_WINDOW, SLOT, profile, new Rng(seed));
	}

	@Test
	void everyPathStartsAtTheCursorAndEndsWellInsideTheSlot() {
		Rect safe = SLOT.inset(SLOT.width() * 0.15);
		for (long seed = 0; seed < 2000; seed++) {
			MousePath path = plan(HUMAN, seed);
			assertEquals(CENTRE_OF_WINDOW, path.at(0));
			Vec2 end = path.at(path.duration());
			assertTrue(safe.contains(end), "seed " + seed + " ended at " + end);
			assertEquals(end, path.at(path.duration() + 1000), "the path holds its end point");
		}
	}

	@Test
	void landingPointsAreScatteredNotStacked() {
		double minX = Double.MAX_VALUE;
		double maxX = -Double.MAX_VALUE;
		double sumX = 0;
		int n = 2000;
		for (long seed = 0; seed < n; seed++) {
			Vec2 end = plan(HUMAN, seed).end();
			minX = Math.min(minX, end.x());
			maxX = Math.max(maxX, end.x());
			sumX += end.x();
		}
		assertTrue(maxX - minX > SLOT.width() * 0.3, "landing spread " + (maxX - minX));
		// The hand comes from the left here, so on average it stops left of centre.
		assertTrue(sumX / n < SLOT.center().x(), "mean landing x " + sumX / n);
	}

	@Test
	void zeroScatterLandsDeadCentre() {
		MouseProfile exact = new MouseProfile(MouseStyle.HUMAN, 1, 1, 1, 0, 0);
		for (long seed = 0; seed < 50; seed++) {
			assertEquals(SLOT.center(), plan(exact, seed).end());
		}
	}

	@Test
	void fartherTargetsTakeLongerButNotInProportion() {
		double near = MousePlanner.fittsTime(100, 32);
		double far = MousePlanner.fittsTime(800, 32);
		assertTrue(far > near);
		assertTrue(far < near * 3, "eight times the distance must cost far less than eight times the time");
		assertTrue(MousePlanner.fittsTime(400, 64) < MousePlanner.fittsTime(400, 32), "bigger slots are quicker to hit");
	}

	@Test
	void speedSettingScalesTravelTime() {
		double normal = 0;
		double fast = 0;
		MouseProfile doubled = new MouseProfile(MouseStyle.HUMAN, 2.0, 1, 1, 0.18, 0.55);
		for (long seed = 0; seed < 300; seed++) {
			normal += plan(HUMAN, seed).duration();
			fast += plan(doubled, seed).duration();
		}
		double ratio = normal / fast;
		assertTrue(ratio > 1.6 && ratio < 2.2, "ratio " + ratio);
	}

	@Test
	void humanPathsAreSmoothAndShapedLikeAReach() {
		for (long seed = 0; seed < 300; seed++) {
			MousePath path = plan(HUMAN, seed);
			assertTrue(path.duration() > 120 && path.duration() < 900, "duration " + path.duration());

			// Sampled every millisecond, the cursor never teleports.
			int steps = (int) Math.ceil(path.duration());
			Vec2 previous = path.at(0);
			double peak = 0;
			double peakAt = 0;
			for (int ms = 1; ms <= steps; ms++) {
				Vec2 now = path.at(ms);
				double speed = now.distanceTo(previous);
				assertTrue(speed < 12, "seed " + seed + ": " + speed + " px in one millisecond");
				if (speed > peak) {
					peak = speed;
					peakAt = ms;
				}
				previous = now;
			}
			// A reach accelerates and then slows down: the top speed is not at either end.
			assertTrue(peakAt > path.duration() * 0.08 && peakAt < path.duration() * 0.7,
					"seed " + seed + ": peak speed at " + peakAt + " of " + path.duration());
		}
	}

	@Test
	void pathsCurveByDifferentAmountsAndBothWays() {
		int left = 0;
		int right = 0;
		Vec2 direction = SLOT.center().minus(CENTRE_OF_WINDOW).normalized();
		Vec2 normal = direction.perpendicular();
		for (long seed = 0; seed < 400; seed++) {
			MousePath path = plan(HUMAN, seed);
			Vec2 middle = path.at(path.duration() * 0.4);
			double side = middle.minus(CENTRE_OF_WINDOW).dot(normal);
			if (side > 2) {
				left++;
			} else if (side < -2) {
				right++;
			}
		}
		assertTrue(left > 60 && right > 60, "bends: " + left + " one way, " + right + " the other");
	}

	@Test
	void longReachesSometimesCorrectAndShortHopsNever() {
		int corrected = 0;
		for (long seed = 0; seed < 500; seed++) {
			if (plan(HUMAN, seed).submovements() > 1) {
				corrected++;
			}
		}
		assertTrue(corrected > 100 && corrected < 450, corrected + " of 500 long reaches had a correction");

		Vec2 adjacent = new Vec2(SLOT.x() - 20, SLOT.center().y());
		for (long seed = 0; seed < 200; seed++) {
			assertEquals(1, MousePlanner.plan(adjacent, SLOT, HUMAN, new Rng(seed)).submovements());
		}
	}

	@Test
	void overshootOnlyHappensWhenAllowed() {
		MouseProfile never = new MouseProfile(MouseStyle.HUMAN, 1, 1, 0, 0, 0.55);
		MouseProfile often = new MouseProfile(MouseStyle.HUMAN, 1, 1, 0, 0.6, 0.55);
		Vec2 direction = SLOT.center().minus(CENTRE_OF_WINDOW).normalized();
		assertEquals(0, countOvershoots(never, direction));
		assertTrue(countOvershoots(often, direction) > 80);
	}

	private static int countOvershoots(MouseProfile profile, Vec2 direction) {
		int count = 0;
		for (long seed = 0; seed < 400; seed++) {
			MousePath path = plan(profile, seed);
			Vec2 end = path.end();
			boolean passed = false;
			for (Vec2 point : path.sample(200)) {
				if (point.minus(end).dot(direction) > 3) {
					passed = true;
				}
			}
			if (passed) {
				count++;
			}
		}
		return count;
	}

	@Test
	void straightStyleIsAStraightLine() {
		MouseProfile linear = new MouseProfile(MouseStyle.LINEAR, 1, 1, 1, 0.5, 0);
		MousePath path = plan(linear, 7);
		Vec2 direction = path.end().minus(path.start()).normalized();
		for (Vec2 point : path.sample(100)) {
			double off = Math.abs(point.minus(path.start()).dot(direction.perpendicular()));
			assertTrue(off < 1e-6, "strayed " + off + " px from the line");
		}
	}

	@Test
	void instantStyleTakesNoTime() {
		MouseProfile instant = new MouseProfile(MouseStyle.INSTANT, 1, 1, 1, 0.5, 0.55);
		MousePath path = plan(instant, 7);
		assertEquals(0, path.duration());
		assertTrue(SLOT.contains(path.at(0.001)));
	}

	@Test
	void aCursorAlreadyOnTheAimPointGoesNowhere() {
		MouseProfile exact = new MouseProfile(MouseStyle.HUMAN, 1, 1, 1, 0.5, 0);
		MousePath path = MousePlanner.plan(SLOT.center(), SLOT, exact, new Rng(1));
		assertEquals(0, path.duration());
	}

	@Test
	void sameSeedSamePath() {
		List<Vec2> first = plan(HUMAN, 99).sample(50);
		List<Vec2> second = plan(HUMAN, 99).sample(50);
		assertEquals(first, second);
	}

	// ---- driver ------------------------------------------------------------------

	private static Vec2 drive(CursorDriver driver, double fromMs, double toMs, Vec2 cursor) {
		for (double t = fromMs; t <= toMs; t += 7) {
			Vec2 put = driver.update(t, cursor);
			if (put == null) {
				return null;
			}
			cursor = put;
		}
		return cursor;
	}

	@Test
	void driverReachesTheEndAndReportsWholePixels() {
		MousePath path = plan(HUMAN, 3);
		CursorDriver driver = new CursorDriver(path, UserInput.OVERRIDE, 48);
		Vec2 cursor = drive(driver, 0, path.duration() + 50, CENTRE_OF_WINDOW);
		assertTrue(driver.finished());
		assertEquals(Math.rint(path.end().x()), cursor.x());
		assertEquals(Math.rint(path.end().y()), cursor.y());
	}

	@Test
	void blendTakesTheKnockThenSteersBack() {
		MousePath path = plan(HUMAN, 3);
		CursorDriver driver = new CursorDriver(path, UserInput.BLEND, 48);
		Vec2 cursor = drive(driver, 0, 60, CENTRE_OF_WINDOW);

		// The player shoves the mouse 50 px to the left between two frames.
		Vec2 shoved = cursor.plus(new Vec2(-50, 0));
		Vec2 next = driver.update(67, shoved);
		double planned = path.at(67).x();
		assertTrue(next.x() < planned - 30, "most of the shove should still show one frame later");

		cursor = drive(driver, 74, path.duration() + 600, next);
		assertTrue(driver.finished());
		assertTrue(cursor.distanceTo(path.end()) < 1.0, "and be gone by the end");
	}

	@Test
	void overrideIgnoresTheShove() {
		MousePath path = plan(HUMAN, 3);
		CursorDriver driver = new CursorDriver(path, UserInput.OVERRIDE, 48);
		Vec2 cursor = drive(driver, 0, 60, CENTRE_OF_WINDOW);
		Vec2 next = driver.update(67, cursor.plus(new Vec2(-50, 0)));
		assertTrue(next.distanceTo(path.at(67)) < 1.0);
	}

	@Test
	void yieldLetsGoOnceThePlayerHasMovedFarEnough() {
		MousePath path = plan(HUMAN, 3);
		CursorDriver driver = new CursorDriver(path, UserInput.YIELD, 48);
		Vec2 cursor = drive(driver, 0, 60, CENTRE_OF_WINDOW);

		Vec2 small = driver.update(67, cursor.plus(new Vec2(10, 0)));
		assertFalse(driver.yielded(), "a twitch is not taking the mouse");
		assertNull(driver.update(74, small.plus(new Vec2(60, 0))));
		assertTrue(driver.yielded());
	}

	@Test
	void roundingIsNotMistakenForThePlayerMoving() {
		MousePath path = plan(HUMAN, 5);
		CursorDriver driver = new CursorDriver(path, UserInput.YIELD, 4);
		assertTrue(drive(driver, 0, path.duration() + 50, CENTRE_OF_WINDOW) != null);
		assertFalse(driver.yielded());
		assertTrue(driver.finished());
	}
}
