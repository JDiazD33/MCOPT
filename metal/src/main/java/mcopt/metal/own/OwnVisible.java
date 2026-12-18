package mcopt.metal.own;

import java.util.Arrays;
import java.util.BitSet;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;

/**
 * -Dmcopt.own.int.visible=true (or =verify): record each slot's position while vanilla fills the visible list.
 * A bit per selected position then gives vanilla order for block entities and reverse order for translucency,
 * without sorting the candidates or walking all the visible sections.
 */
public final class OwnVisible {
	public static final String MODE = System.getProperty("mcopt.own.int.visible", "false");
	public static final boolean ON = "true".equals(MODE), VERIFY = "verify".equals(MODE);

	private static int generation = 1;
	private static int[] position = new int[0], stamp = new int[0];
	/** A mesh can be published from a worker. Only the render thread touches the position masks. */
	private static final ConcurrentHashMap<SectionRenderDispatcher.RenderSection, Boolean> WITH_BE = new ConcurrentHashMap<>();
	private static final BitSet BLOCK_ENTITIES = new BitSet(), TRANSLUCENT = new BitSet();
	private static int[] slotAt = new int[0], slotScratch = new int[256];
	private static BitSet cachedCandidates;
	private static int cachedVersion, cachedCount;

	private OwnVisible() {
	}

	/** Render thread: vanilla cleared its visible list. Zero is reserved for never-seen slots. */
	public static void cleared() {
		cachedCandidates = null;
		if (++generation == 0) {
			Arrays.fill(stamp, 0);
			generation = 1;
		}
	}

	/** Render thread: vanilla is adding this section at position at (the list's size before the add). */
	public static void added(int slot, int at) {
		if (slot >= stamp.length) {
			int cap = Math.max(1024, Integer.highestOneBit(slot) * 2);
			stamp = Arrays.copyOf(stamp, cap);
			position = Arrays.copyOf(position, cap);
		}
		stamp[slot] = generation;
		position[slot] = at;
	}

	/** Any thread: a section's mesh was set; remember it if the new mesh renders block entities. */
	public static void meshSet(SectionRenderDispatcher.RenderSection section) {
		if (!section.getSectionMesh().getRenderableBlockEntities().isEmpty()) WITH_BE.put(section, Boolean.TRUE);
	}

	/** Render thread: indices into vanilla's current list. No section references survive in the scratch space. */
	public static BitSet visibleWithBlockEntities() {
		BLOCK_ENTITIES.clear();
		for (SectionRenderDispatcher.RenderSection s : WITH_BE.keySet()) {
			int i = s.index;
			if (i < stamp.length && stamp[i] == generation) {
				BLOCK_ENTITIES.set(position[i]);
			} else if (s.getSectionMesh().getRenderableBlockEntities().isEmpty()) {
				WITH_BE.remove(s, Boolean.TRUE);
				// A worker may have published a new mesh between the read and the removal.
				meshSet(s);
			}
		}
		return BLOCK_ENTITIES;
	}

	/** A new ViewArea can reuse both slot numbers and the candidate version of the old one. */
	public static void levelReset() {
		WITH_BE.clear();
		cleared();
	}

	/** Render thread: selected slots in far-to-near order, reused until the visible list or candidate set changes. */
	public static int[] visibleSlotsReversed(BitSet candidates, int candidatesVersion, int[] count) {
		if (candidates == cachedCandidates && candidatesVersion == cachedVersion) {
			count[0] = cachedCount;
			return slotScratch;
		}
		TRANSLUCENT.clear();
		// Visible positions are dense and each section appears once, so they fit in the slot capacity.
		if (slotAt.length < position.length) slotAt = new int[position.length];
		for (int i = candidates.nextSetBit(0); i >= 0; i = candidates.nextSetBit(i + 1)) {
			if (i >= stamp.length || stamp[i] != generation) continue;
			int at = position[i];
			slotAt[at] = i;
			TRANSLUCENT.set(at);
		}
		int n = 0;
		for (int at = TRANSLUCENT.length() - 1; at >= 0; at = TRANSLUCENT.previousSetBit(at - 1)) {
			if (n == slotScratch.length) slotScratch = Arrays.copyOf(slotScratch, n * 2);
			slotScratch[n++] = slotAt[at];
		}
		count[0] = cachedCount = n;
		cachedCandidates = candidates;
		cachedVersion = candidatesVersion;
		return slotScratch;
	}
}
