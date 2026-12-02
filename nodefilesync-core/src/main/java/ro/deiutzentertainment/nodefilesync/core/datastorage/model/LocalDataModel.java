package ro.deiutzentertainment.nodefilesync.core.datastorage.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import ro.deiutzentertainment.nodefilesync.proto.TLocalStatus;

import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class LocalDataModel {

    private List<TLocalStatus> data;


}
