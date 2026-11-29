package ro.deiutzentertainment.connection.handler;

import ro.deiutzentertainment.config.Config;
import ro.deiutzentertainment.config.ConfigFile;

import java.io.File;

public interface ConnectionHandler {

    int SIZE_PACKET = (int) ConfigFile.instance().getConfig(Config.PACKET_SIZE);

    void Start();

    void Stop();

    default File getFile(String name, boolean createFolders, int type){
        File folderSave =  ( type == 0 ? ConfigFile.instance().getSaveGameFolder() : ConfigFile.instance().getDataGameFolder()) ;
        if(!folderSave.exists() & createFolders)
            folderSave.mkdirs();
        return new File(folderSave,name+".zip");
    }

}
