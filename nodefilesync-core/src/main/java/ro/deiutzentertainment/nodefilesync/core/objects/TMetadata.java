package ro.deiutzentertainment.objects;


import java.util.List;

public record TMetadata(String id, int version, byte[] checkSum, List<TFileMetadata> files) {
    
}