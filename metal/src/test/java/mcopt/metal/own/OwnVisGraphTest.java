package mcopt.metal.own;

import java.util.Random;
import java.util.function.IntPredicate;
import net.minecraft.client.renderer.chunk.VisGraph;
import net.minecraft.client.renderer.chunk.VisibilitySet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OwnVisGraphTest {
	private static final Direction[] DIRECTIONS = Direction.values();

	@Test
	void boundariesAndDisconnectedRegions() {
		compare("empty", i -> false);
		compare("full", i -> true);
		compare("255 blocks", i -> i < 255);
		compare("256 blocks", i -> i < 256);
		compare("sealed cavity", i -> edge(i) || edge(i >> 4) || edge(i >> 8));
		compare("checkerboard", i -> ((i ^ (i >> 4) ^ (i >> 8)) & 1) == 0);
		compare("parallel tunnels", i -> (i & 0x110) != 0);
		compare("alternating runs", i -> (i & 1) != 0 && (i & 0x10) == 0);
		for (int axis : new int[] {0, 4, 8}) {
			compare("wall " + axis, i -> (i >> axis & 15) == 7);
			compare("tunnel " + axis, i -> (i | 15 << axis) != (0x888 | 15 << axis));
			compare("slit " + axis, i -> (i >> axis & 15) == 7 && i != 0x777);
		}
	}

	private static boolean edge(int i) {
		return (i & 15) == 0 || (i & 15) == 15;
	}

	@Test
	void matchesMinecraftAcrossDensitiesAndRepeatedWorkspaceUse() {
		Random random = new Random(263);
		for (int sample = 0; sample < 2000; sample++) {
			int density = random.nextInt(100);
			compare("sample " + sample, i -> random.nextInt(100) < density);
		}
	}

	private static void compare(String name, IntPredicate opaque) {
		VisGraph vanilla = new VisGraph();
		OwnVisGraph graph = OwnVisGraph.get();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int i = 0; i < 4096; i++) {
			if (!opaque.test(i)) continue;
			vanilla.setOpaque(pos.set(-32 + (i & 15), -64 + (i >> 4 & 15), 48 + (i >> 8)));
			graph.setOpaque(i);
		}
		VisibilitySet expected = vanilla.resolve(), actual = graph.resolve();
		for (Direction a : DIRECTIONS) for (Direction b : DIRECTIONS) {
			assertEquals(expected.visibilityBetween(a, b), actual.visibilityBetween(a, b), () -> name + " " + a + " / " + b);
		}
	}
}
