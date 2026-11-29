package ro.deiutzentertainment.objects;

import java.util.List;

public record TFileMetadata(String id, String folderPath, String nameWithExtension, byte[] checkSum,
                            List<TFileChunkMetadata> chunks) {


}
