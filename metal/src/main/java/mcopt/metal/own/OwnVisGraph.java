package mcopt.metal.own;

import java.util.Arrays;
import net.minecraft.client.renderer.chunk.VisibilitySet;
import net.minecraft.core.Direction;

/**
 * Section visibility for the own mesher. Like 26.3's VisGraph, each open component touching the boundary
 * connects every pair of faces it touches. Flood whole runs along X, with one workspace per compile thread.
 */
final class OwnVisGraph {
	static final boolean ON = Boolean.getBoolean("mcopt.own.mesh.vis");
	private static final ThreadLocal<OwnVisGraph> LOCAL = ThreadLocal.withInitial(OwnVisGraph::new);
	private static final Direction[] DIRECTIONS = Direction.values();
	private static final int ALL_FACES = (1 << 6) - 1;

	// OwnMesher visits x | y << 4 | z << 8. Each row's low 16 bits mark opaque or already claimed cells.
	private final int[] blocked = new int[256];
	// At most eight disjoint open runs in a 16-cell row. Claim on push so each run enters only once.
	private final int[] stack = new int[256 * 8];
	private int opaque;

	static OwnVisGraph get() {
		OwnVisGraph g = LOCAL.get();
		Arrays.fill(g.blocked, 0);
		g.opaque = 0;
		return g;
	}

	/** Once per opaque cell, using the linear index from the mesher's block loop. */
	void setOpaque(int index) {
		this.blocked[index >>> 4] |= 1 << (index & 15);
		this.opaque++;
	}

	VisibilitySet resolve() {
		VisibilitySet set = new VisibilitySet();
		if (this.opaque < 256) {
			set.setAll(true);
			return set;
		}
		if (this.opaque == 4096) return set;

		for (int row = 0; row < 256; row++) {
			int y = row & 15, z = row >>> 4;
			int boundary = y == 0 || y == 15 || z == 0 || z == 15 ? 0xffff : 0x8001;
			int seeds;
			while ((seeds = boundary & ~this.blocked[row]) != 0) {
				int faces = this.flood(row, Integer.lowestOneBit(seeds));
				if (faces == ALL_FACES) {
					set.setAll(true);
					return set;
				}
				// VisibilitySet.set writes both directions, including the same-face diagonal.
				for (int a = 0; a < 6; a++) {
					if ((faces & 1 << a) == 0) continue;
					for (int b = a; b < 6; b++) if ((faces & 1 << b) != 0) set.set(DIRECTIONS[a], DIRECTIONS[b], true);
				}
			}
		}
		return set;
	}

	/** Queue every unvisited run in this row overlapping the incoming X mask. */
	private int claim(int row, int mask, int top) {
		int walls = this.blocked[row];
		int open;
		while ((open = mask & ~walls) != 0) {
			int seed = Integer.lowestOneBit(open);
			// First open bit after the preceding wall (or bit 0), then the next wall (or bit 16).
			int left = Integer.highestOneBit(((walls & (seed - 1)) << 1) | 1);
			int right = Integer.lowestOneBit((walls | 0x10000) & -seed);
			int run = right - left;
			walls |= run;
			this.stack[top++] = row << 16 | run;
		}
		this.blocked[row] = walls;
		return top;
	}

	private int flood(int row, int seed) {
		int top = this.claim(row, seed, 0), faces = 0;
		while (top != 0) {
			int entry = this.stack[--top];
			int r = entry >>> 16, run = entry & 0xffff;
			if ((run & 1) != 0) faces |= 1 << Direction.WEST.ordinal();
			if ((run & 0x8000) != 0) faces |= 1 << Direction.EAST.ordinal();
			if ((r & 15) == 0) faces |= 1 << Direction.DOWN.ordinal();
			else top = this.claim(r - 1, run, top);
			if ((r & 15) == 15) faces |= 1 << Direction.UP.ordinal();
			else top = this.claim(r + 1, run, top);
			if (r < 16) faces |= 1 << Direction.NORTH.ordinal();
			else top = this.claim(r - 16, run, top);
			if (r >= 240) faces |= 1 << Direction.SOUTH.ordinal();
			else top = this.claim(r + 16, run, top);
			if (faces == ALL_FACES) break;
		}
		return faces;
	}
}
