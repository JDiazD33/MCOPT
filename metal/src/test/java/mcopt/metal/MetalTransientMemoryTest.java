package mcopt.metal;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import java.nio.ByteBuffer;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryUtil;

import static org.junit.jupiter.api.Assertions.*;

class MetalTransientMemoryTest {
	private static final int VERTEX = GpuBuffer.USAGE_VERTEX;

	@Test
	void sharedStorageUploadsAndLifetime() throws Exception {
		MetalDevice device = new MetalDevice();
		try {
			MetalEncoder encoder = (MetalEncoder) device.createCommandEncoder();
			MetalTransientMemory memory = encoder.transientMemory;
			ByteBuffer a = ByteBuffer.allocateDirect(8).put(new byte[] {0, 1, 2, 3, 4, 5}).flip().position(2);
			ByteBuffer b = ByteBuffer.wrap(new byte[] {6, 7, 8, 9}).position(1).asReadOnlyBuffer();
			GpuBufferSlice first = memory.uploadGpu(a, 16, VERTEX);
			assertEquals(16, first.length());
			assertEquals(VERTEX, first.buffer().usage());
			assertFalse(first.buffer().isClosed());
			assertEquals(2, read(first, 0));
			assertEquals(5, read(first, 3));

			GpuBufferSlice packed = memory.uploadStaging(List.of(a, b), 32, VERTEX);
			assertEquals(32, packed.offset());
			assertEquals(64, packed.length());
			assertEquals(2, read(packed, 0));
			assertEquals(5, read(packed, 3));
			assertEquals(7, read(packed, 32));
			assertEquals(9, read(packed, 34));

			List<GpuBufferSlice> separate = memory.multiUploadGpu(List.of(b, a), 16, VERTEX);
			assertEquals(7, read(separate.get(0), 0));
			assertEquals(5, read(separate.get(1), 3));
			assertEquals(2, a.position());
			assertEquals(1, b.position());
			try (var mapped = memory.allocateGpuMapped(32, 256, VERTEX)) {
				assertEquals(0, mapped.slice().offset() % 256);
				mapped.data().put(31, (byte) 64);
				assertEquals(64, read(mapped.slice(), 31));
			}
			assertThrows(IllegalStateException.class, () -> first.map(true, false));
			encoder.submit();
			assertTrue(first.buffer().isClosed());
			encoder.waitIdle();
			// Leave only one element at the end of the 1 MiB block. The allocator is allowed
			// to return a shorter slice when the caller supplies a smaller minimum.
			assertFalse(memory.allocateGpu((1 << 20) - 16, 16, VERTEX).buffer().isClosed());
			ByteBuffer input = ByteBuffer.allocateDirect(64).put(15, (byte) 95);
			GpuBufferSlice tail = memory.uploadStaging(input, 16, VERTEX, 16, 16);
			assertEquals(16, tail.length());
			assertEquals(95, read(tail, 15));
			encoder.submit();
		} finally {
			device.close();
		}
	}

	private static byte read(GpuBufferSlice slice, int offset) {
		return MemoryUtil.memGetByte(((MetalBuffer) slice.buffer()).address + slice.offset() + offset);
	}

	@Test
	void renameReusesOnlyRetiredBuffers() throws Exception {
		MetalDevice device = new MetalDevice();
		try {
			MetalEncoder encoder = (MetalEncoder) device.createCommandEncoder();
			MetalBuffer buffer = (MetalBuffer) device.createBuffer(null, VERTEX, 64);
			long first = buffer.handle;
			assertTrue(buffer.rename());
			assertNotEquals(first, buffer.handle);
			encoder.submit();
			encoder.waitIdle();
			assertTrue(buffer.rename());
			assertEquals(first, buffer.handle);
			buffer.close();
			encoder.submit();
		} finally {
			device.close();
		}
	}
}
