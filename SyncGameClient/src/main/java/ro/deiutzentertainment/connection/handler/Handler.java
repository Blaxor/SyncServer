package ro.deiutzentertainment.connection.handler;

import ro.deiutzentertainment.config.Config;
import ro.deiutzentertainment.config.ConfigConnection;

import java.io.File;

public interface Handler {
    int SIZE_PACKET = (int) ConfigConnection.getInstance().getConfig(Config.BATCH_SIZE);
    String FILE_EXTENSION = ".zip";
    void Start();
    void Stop();


    default File getTempFile(){
        File tempFolder = ConfigConnection.getInstance().getTempFolder();
        if(!tempFolder.exists())
            tempFolder.mkdirs();
        return new File(tempFolder,"temp" + FILE_EXTENSION);
    }



}
