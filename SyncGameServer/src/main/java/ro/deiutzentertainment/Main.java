package ro.deiutzentertainment;

import ro.deiutzentertainment.config.Config;
import ro.deiutzentertainment.config.ConfigFile;
import ro.deiutzentertainment.connection.ConnectionManager;

public class Main {

    private static int port;
    public static void main(String[] args) {

        port = (int) ConfigFile.instance().getConfig(Config.PORT);
        ConnectionManager connectionManager = new ConnectionManager(port);



    }
}