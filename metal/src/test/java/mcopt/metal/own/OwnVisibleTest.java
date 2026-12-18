package mcopt.metal.own;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.Random;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

class OwnVisibleTest {
	@AfterEach
	void reset() {
		OwnVisible.levelReset();
	}

	@Test
	void filtersInReverseVisibleOrder() {
		Random random = new Random(263);
		ArrayList<Integer> slots = new ArrayList<>();
		for (int i = 0; i < 8192; i++) slots.add(i);
		BitSet candidates = new BitSet();
		for (int frame = 0; frame < 80; frame++) {
			OwnVisible.cleared();
			Collections.shuffle(slots, random);
			int visible = random.nextInt(slots.size() + 1);
			for (int i = 0; i < visible; i++) OwnVisible.added(slots.get(i), i);
			for (int change = 0; change < 2; change++) {
				candidates.clear();
				for (int i = 0; i < slots.size(); i++) if (random.nextBoolean()) candidates.set(i);
				candidates.set(1 << 18); // beyond any slot seen
				int[] expected = slots.subList(0, visible).reversed().stream().mapToInt(Integer::intValue).filter(candidates::get).toArray();
				assertArrayEquals(expected, order(candidates, change));
				assertArrayEquals(expected, order(candidates, change)); // cached frame
			}
		}
	}

	@Test
	void candidateIdentityAndLevelChangeInvalidateOrder() {
		BitSet a = new BitSet(), b = new BitSet();
		a.set(42);
		b.set(9);
		OwnVisible.added(42, 0);
		OwnVisible.added(9, 1);
		assertArrayEquals(new int[] {42}, order(a, 1));
		assertArrayEquals(new int[] {9}, order(b, 1));
		OwnVisible.levelReset();
		assertArrayEquals(new int[0], order(b, 1));
		OwnVisible.cleared();
		OwnVisible.added(9, 0);
		assertArrayEquals(new int[] {9}, order(b, 1));
	}

	private static int[] order(BitSet candidates, int version) {
		int[] count = new int[1];
		int[] slots = OwnVisible.visibleSlotsReversed(candidates, version, count);
		return Arrays.copyOf(slots, count[0]);
	}
}
