package ro.deiutzentertainment.nodefilesync.core.objects;


import java.util.List;

public record TMetadata(String id, int version, byte[] checkSum, List<TFileMetadata> files) {
    
}