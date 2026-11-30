package ro.deiutzentertainment.nodefilesync.core.datastorage;

import com.google.gson.Gson;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import ro.deiutzentertainment.nodefilesync.core.datastorage.model.LocalDataModel;

import java.io.*;

@Slf4j
public class ApplicationDataHelper {

    private static ApplicationDataHelper instance;
    private static Gson gson = new Gson();

    public static ApplicationDataHelper getInstance() {
        if (instance == null) {
            instance = new ApplicationDataHelper();
        }
        return instance;
    }

    private String rootFolderPath;
    private File rootFolderFile;

    private ApplicationDataHelper() {
        log.info("Initializing the ApplicationDataHelper...");
        rootFolderPath = System.getenv("LOCALAPPDATA") + "/SyncDataApp";
        log.info("Using path \"{}\" for the local app data storage", rootFolderPath);
        rootFolderFile = new File(rootFolderPath);
        if (!rootFolderFile.exists()) {
            rootFolderFile.mkdirs();
        }
    }


    public File getDataFile(DataFileType dataFileType) {
        File file = new File(rootFolderPath + dataFileType.getPath(), dataFileType.getName());
        if (!file.exists()) {
            try {
                file.createNewFile();
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
        return file;
    }

    @SneakyThrows
    public LocalDataModel getLocalData() {
        File file = getDataFile(DataFileType.LOCAL_FILE_PATHS);
        LocalDataModel result;
        try (FileReader fileReader = new FileReader(file)) {
            result = gson.fromJson(fileReader, LocalDataModel.class);
        }
        if (result == null)
            result = new LocalDataModel();
        return result;
    }

    @SneakyThrows
    public void updateLocalData(LocalDataModel localDataModel) {
        File file = getDataFile(DataFileType.LOCAL_FILE_PATHS);
        file.delete();
        file = getDataFile(DataFileType.LOCAL_FILE_PATHS);
        String json = gson.toJson(localDataModel);

        try (BufferedWriter fileWriter = new BufferedWriter(new FileWriter(file))) {
            fileWriter.write(json);
            fileWriter.flush();
        }
    }


}
