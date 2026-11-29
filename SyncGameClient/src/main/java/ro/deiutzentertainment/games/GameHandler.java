package ro.deiutzentertainment.games;

import ro.deiutzentertainment.games.data.Game;

public interface GameHandler {

    void saveGameSave(Game game);
    void loadGameSave(Game game);

    void saveGameData(Game game);

    void loadGameData(Game game);

    String getIdHandler();



}
