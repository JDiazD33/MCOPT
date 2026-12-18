package mcopt.metal.own;

import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

class OwnSubBoxesTest {
	@Test
	void matchesExhaustiveSplitsInEveryBucket() {
		Random random = new Random(263);
		for (int sample = 0; sample < 500; sample++) {
			int[][] lo = new int[7][128], hi = new int[7][128];
			int[] allLo = new int[7 * 128], allHi = new int[allLo.length];
			int[] runs = new int[14 * OwnTerrain.RUN_INTS];
			int first = 0, at = 0;
			for (int b = 0; b < 7; b++) {
				int index = 0;
				for (int units = random.nextInt(3); units > 0; units--) {
					int count = 1 + random.nextInt(64);
					int[] min = {255, 255, 255}, max = new int[3];
					for (int i = 0; i < count; i++) {
						int l = 0, h = 0;
						for (int a = 0; a < 3; a++) {
							// Typical cell, a flat axis, or the whole byte range including clamped offsets.
							int x = sample % 10 == 0 ? random.nextInt(256) : 16 + random.nextInt(8);
							int y = Math.min(255, x + random.nextInt(3));
							if (sample % 3 == 0 && a == b / 2) x = y = 24;
							min[a] = Math.min(min[a], x);
							max[a] = Math.max(max[a], y);
							l |= x << (8 * a);
							h |= y << (8 * a);
						}
						allLo[first + i] = lo[b][index] = l;
						allHi[first + i] = hi[b][index++] = h;
					}
					runs[at++] = first;
					runs[at++] = count;
					runs[at++] = b;
					at++; // plane
					runs[at++] = min[0] | min[1] << 8 | min[2] << 16;
					runs[at++] = max[0] | max[1] << 8 | max[2] << 16;
					first += count;
				}
			}
			runs = Arrays.copyOf(runs, at);
			assertArrayEquals(OwnQuads.subboxes(runs, allLo, allHi, null), OwnSubBoxes.build(runs, lo, hi), "sample " + sample);
		}
	}
}
