package websocket.messages;

import chess.ChessGame;
import model.GameData;

public class GameMessage extends ServerMessage {

    public GameData game;

    public GameMessage(GameData game) {
        super(ServerMessageType.LOAD_GAME);
        this.game = game;
    }
}
