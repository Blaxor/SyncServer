package ro.deiutzentertainment.nodefilesync.core.transfer;

import com.github.luben.zstd.Zstd;
import com.github.luben.zstd.ZstdCompressCtx;
import com.github.luben.zstd.ZstdException;

/**
 * Compresses and decompresses bytes sent between devices and the server (every chunk and file
 * list in transit, always on, no setting). Hashing happens on the original bytes before
 * compression and is verified by the caller after decompression; this codec only moves bytes
 * through zstd and enforces a caller-supplied cap on the decompressed size, checked against the
 * frame's declared content size before any decompression buffer is allocated.
 */
public final class TransitCodec {

    private TransitCodec() {
    }

    public static byte[] compress(byte[] data) {
        try (ZstdCompressCtx ctx = new ZstdCompressCtx()) {
            ctx.setChecksum(true);
            return ctx.compress(data);
        }
    }

    /**
     * @param maxDecompressedSizeBytes rejects data whose declared decompressed size exceeds this,
     *                                 without allocating a buffer for it
     */
    public static byte[] decompress(byte[] compressed, long maxDecompressedSizeBytes) {
        long declaredSize = Zstd.getFrameContentSize(compressed);
        if (declaredSize < 0) {
            throw new CorruptedTransitDataException("not a valid zstd frame");
        }
        if (declaredSize > maxDecompressedSizeBytes) {
            throw new TransitSizeLimitExceededException(declaredSize, maxDecompressedSizeBytes);
        }
        try {
            byte[] decompressed = Zstd.decompress(compressed, (int) declaredSize);
            if (Zstd.isError(decompressed.length)) {
                throw new CorruptedTransitDataException(Zstd.getErrorName(decompressed.length));
            }
            return decompressed;
        } catch (ZstdException e) {
            throw new CorruptedTransitDataException(e.getMessage(), e);
        }
    }

    public static class CorruptedTransitDataException extends RuntimeException {
        public CorruptedTransitDataException(String message) {
            super(message);
        }

        public CorruptedTransitDataException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public static class TransitSizeLimitExceededException extends RuntimeException {
        public TransitSizeLimitExceededException(long declaredSize, long limit) {
            super("declared decompressed size " + declaredSize + " exceeds limit " + limit);
        }
    }
}
