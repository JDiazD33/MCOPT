package mcopt.metal.own;

import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryUtil;

import static org.junit.jupiter.api.Assertions.*;

class OwnQuadsTest {
	private static final float[] UV = {0, 0, 1, 0, 1, 1, 0, 1};
	private static final int[] LIGHT = {0, 1, 2, 3};

	private static void emit(OwnQuads.Layer layer, float x, float y, float z, float tilt, int color) {
		layer.quad(new float[] {x, y, z + tilt, x + 1, y, z, x + 1, y + 1, z, x, y + 1, z},
			new int[] {color, color, color, color}, UV, LIGHT);
	}

	@Test
	void uniformShadingStillChecksEveryCornerBeforeAcceptingTheTint() {
		long quad = MemoryUtil.nmemCalloc(1, OwnQuads.QUAD + OwnQrec.BYTES + 16);
		long record = quad + OwnQuads.QUAD, decoded = record + OwnQrec.BYTES;
		try {
			int tint = 0x80a15bd7;
			for (int grey = 0; grey <= 255; grey++) {
				int greys = grey * 0x01010101;
				int colour = OwnQrec.colour(tint, grey);
				for (int i = 0; i < 4; i++) MemoryUtil.memPutInt(quad + 16L * i + 8, colour);
				assertTrue(OwnQrec.write(record, quad, true, greys, tint));
				assertEquals(greys, MemoryUtil.memGetInt(record + 28));
				for (int i = 0; i < 4; i++) {
					OwnQrec.decode(record, i, decoded, 0);
					assertEquals(colour, MemoryUtil.memGetInt(decoded + 8));
				}
			}
			// A mismatched, non-grey corner must use the original uncompressed quad.
			for (int i = 0; i < 4; i++) {
				long corner = quad + 16L * i + 8;
				MemoryUtil.memPutInt(corner, tint ^ 1);
				assertFalse(OwnQrec.write(record, quad, true, -1, tint));
				MemoryUtil.memPutInt(corner, tint);
			}
		} finally {
			MemoryUtil.nmemFree(quad);
		}
	}

	@Test
	void orderKeepsVertexRecordsAndMetadataTogetherAcrossGrowthAndReuse() {
		Random random = new Random(263);
		assertTrue(OwnQuads.CELL && OwnQrec.ON);
		for (int n : new int[] {3, 257, 15, 1024, 64, 1}) {
			OwnQuads.Layer layer = OwnQuads.get().layers[0];
			long[] keys = new long[n];
			for (int i = 0; i < n; i++) {
				emit(layer, random.nextInt(16), random.nextInt(16), random.nextInt(17), 0, 0xff000000 | i);
				layer.mat[4][i] = i;
				keys[i] = OwnQuads.key(4, layer.plane[4][i], layer.lo[4][i], i);
			}
			assertEquals(n, layer.count[4]);
			int[] lo = layer.lo[4].clone(), hi = layer.hi[4].clone();
			float[] plane = layer.plane[4].clone();
			Arrays.sort(keys);
			int[] runs = layer.runs(32);
			assertSame(runs, layer.runs(32));
			int next = 0;
			for (int j = 0; j < runs.length; j += OwnTerrain.RUN_INTS) {
				assertEquals(next, runs[j]);
				int length = runs[j + 1];
				assertTrue(length > 0 && length <= 32);
				long cell = keys[next] >>> 38;
				for (int end = next + length; next < end; next++) assertEquals(cell, keys[next] >>> 38);
				if (next < n && length < 32) assertNotEquals(cell, keys[next] >>> 38);
			}
			assertEquals(n, next);
			for (int i = 0; i < n; i++) {
				int q = (int) (keys[i] & 0xffffff);
				assertEquals(q, layer.mat[4][i]);
				assertEquals(plane[q], layer.plane[4][i]);
				assertEquals(lo[q], layer.lo[4][i]);
				assertEquals(hi[q], layer.hi[4][i]);
				assertEquals(0xff000000 | q, MemoryUtil.memGetInt(layer.addr[4] + 64L * i + 8));
				assertEquals(0xff000000 | q, MemoryUtil.memGetInt(layer.qaddr[4] + 40L * i + 24));
			}
		}
	}

	@Test
	void nearTiesRespectToleranceAndLayerOrderAcrossRepeatedCompiles() {
		assertTrue(OwnTieGroups.X_ONLY && OwnPosTable.ON);
		float tol = (float) OwnTieGroups.TOL;
		for (int varyingLayer : new int[] {0, 1}) {
			for (float delta : new float[] {0, tol / 2, -tol, 1.5f * tol, tol, -1.5f * tol}) {
				for (boolean tilt : new boolean[] {false, true}) {
					OwnQuads q = OwnQuads.get();
					emit(q.layers[1 - varyingLayer], 1, 2, 8, 0, -1);
					emit(q.layers[varyingLayer], 1, 2, tilt ? 8 : 8 + delta, tilt ? delta : 0, -1);
					int[] groups = OwnTieGroups.build(q, 32).groups();
					int[] expected = Math.abs(delta) <= tol ? new int[] {1, 1, 1, OwnTieGroups.X | 2, 0, 64} : new int[] {1, 1, 0};
					assertArrayEquals(expected, groups, "layer " + varyingLayer + " delta " + delta + " tilt " + tilt);
				}
			}
		}
	}
}
