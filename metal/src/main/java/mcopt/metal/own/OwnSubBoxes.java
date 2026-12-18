package mcopt.metal.own;

import java.util.Arrays;

/**
 * Split each draw unit into two boxes for the GPU occlusion test. A split depends only on the
 * whole-block minimum of a quad along the chosen axis. Group equal minima once, then combine
 * prefix and suffix bounds instead of scanning all the quads again for every possible plane.
 */
final class OwnSubBoxes {
	private static final ThreadLocal<OwnSubBoxes> LOCAL = ThreadLocal.withInitial(OwnSubBoxes::new);

	// A coordinate from OwnTerrain.box occupies one byte. -1 cannot be a packed 24-bit box.
	private final int[] low = new int[256], high = new int[256];
	private final int[] suffixLow = new int[256], suffixHigh = new int[256];

	static int[] build(int[] runs, int[][] lows, int[][] highs) {
		OwnSubBoxes scratch = LOCAL.get();
		int[] out = new int[runs.length / OwnTerrain.RUN_INTS * 2];
		int bucket = -1, base = 0;
		for (int r = 0, at = 0; r < runs.length; r += OwnTerrain.RUN_INTS, at += 2) {
			// Runs are contiguous in bucket order, and never cross a bucket boundary.
			if (runs[r + 2] != bucket) {
				bucket = runs[r + 2];
				base = runs[r];
			}
			if (runs[r + 1] > 1) scratch.split(lows[bucket], highs[bucket], runs[r] - base, runs[r + 1],
				runs[r + 4], runs[r + 5], out, at);
		}
		return out;
	}

	private void split(int[] lo, int[] hi, int first, int count, int unionLow, int unionHigh, int[] out, int at) {
		int best = area(unionLow, unionHigh);
		for (int shift = 0; shift <= 16 && best > 0; shift += 8) {
			int start = unionLow >>> shift & 255, end = unionHigh >>> shift & 255;
			if (start == end) continue;
			Arrays.fill(this.low, start, end + 1, -1);
			int last = start;
			for (int i = first; i < first + count; i++) {
				int bin = lo[i] >>> shift & 255;
				last = Math.max(last, bin);
				if (this.low[bin] == -1) {
					this.low[bin] = lo[i];
					this.high[bin] = hi[i];
				} else {
					this.low[bin] = min(this.low[bin], lo[i]);
					this.high[bin] = max(this.high[bin], hi[i]);
				}
			}
			if (last == start) continue;

			int bl = this.low[last], bh = this.high[last];
			this.suffixLow[last] = bl;
			this.suffixHigh[last] = bh;
			for (int bin = last - 1; bin > start; bin--) {
				if (this.low[bin] != -1) {
					bl = min(bl, this.low[bin]);
					bh = max(bh, this.high[bin]);
				}
				this.suffixLow[bin] = bl;
				this.suffixHigh[bin] = bh;
			}

			// Visit X/Y/Z, then increasing planes, retaining the first minimum as in the reference.
			int al = 0xffffff, ah = 0;
			for (int bin = start; bin < last; bin++) {
				if (this.low[bin] == -1) continue; // the partition didn't change
				al = min(al, this.low[bin]);
				ah = max(ah, this.high[bin]);
				bl = this.suffixLow[bin + 1];
				bh = this.suffixHigh[bin + 1];
				int cost = area(al, ah) + area(bl, bh);
				if (cost >= best) continue;
				best = cost;
				// Each difference is nonnegative per byte, so subtraction cannot borrow across axes.
				int a = offsets(al - unionLow) | offsets(unionHigh - ah) << 12;
				int b = offsets(bl - unionLow) | offsets(unionHigh - bh) << 12;
				out[at] = a & 0xffff;
				out[at + 1] = a >>> 16 | b << 8;
			}
		}
	}

	private static int min(int a, int b) {
		return Math.min(a & 255, b & 255) | Math.min(a & 0xff00, b & 0xff00) | Math.min(a & 0xff0000, b & 0xff0000);
	}

	private static int max(int a, int b) {
		return Math.max(a & 255, b & 255) | Math.max(a & 0xff00, b & 0xff00) | Math.max(a & 0xff0000, b & 0xff0000);
	}

	private static int area(int lo, int hi) {
		int size = hi - lo, x = size & 255, y = size >>> 8 & 255, z = size >>> 16;
		return x * y + y * z + z * x; // half the surface area, sufficient for comparison
	}

	private static int offsets(int d) {
		return Math.min(15, d & 255) | Math.min(15, d >>> 8 & 255) << 4 | Math.min(15, d >>> 16) << 8;
	}
}
