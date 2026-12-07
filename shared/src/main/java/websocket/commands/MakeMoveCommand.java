package websocket.commands;

import chess.ChessGame;
import chess.ChessMove;

import static websocket.commands.UserGameCommand.CommandType.MAKE_MOVE;

public class MakeMoveCommand extends UserGameCommand {
    public ChessMove move;

    public MakeMoveCommand(String authToken, Integer gameID, ChessMove move, ChessGame.TeamColor color) {
        super(MAKE_MOVE, authToken, gameID, color);
        this.move = move;
    }
}
