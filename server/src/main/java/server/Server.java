package server;

import chess.ChessGame;
import chess.ChessMove;
import chess.ChessPosition;
import chess.InvalidMoveException;
import com.google.gson.Gson;
import dataaccess.DataAccessException;
import io.javalin.*;
import io.javalin.http.Context;
import io.javalin.websocket.WsCloseContext;
import io.javalin.websocket.WsConnectContext;
import io.javalin.websocket.WsMessageContext;
import model.GameData;
import model.UserData;
import org.eclipse.jetty.websocket.api.Session;
import service.Service;
import service.ServiceResponse;
import websocket.commands.MakeMoveCommand;
import websocket.commands.UserGameCommand;
import websocket.messages.ErrorMessage;
import websocket.messages.GameMessage;
import websocket.messages.NotificationMessage;
import websocket.messages.ServerMessage;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static chess.ChessGame.TeamColor.BLACK;
import static chess.ChessGame.TeamColor.WHITE;
import static websocket.messages.ServerMessage.ServerMessageType.*;

public class Server {

    private final Javalin javalin;
    
    private Service service;
    private SessionMapper mapper;

    public Server() {

        this.service = new Service("SQL");
        this.mapper = new SessionMapper();

        javalin = Javalin.create(config -> config.staticFiles.add("web"))

                .delete("/db", this::clear)
                .post("/user", this::register)
                .post("/session", this::login)
                .delete("/session", this::logout)
                .get("/game", this::listGames)
                .post("/game", this::createGame)
                .put("/game", this::joinGame)
                .ws("/ws", ws -> {
                    ws.onConnect(this::onConnect);
                    ws.onMessage(this::onMessage);
                    ws.onClose(this::onClose);
                });

                ;
    }

    private void onConnect(WsConnectContext ctx) {
        ctx.session.setIdleTimeout(Duration.ZERO);
        System.out.println("Connection opened");
    }

    private void onMessage(WsMessageContext ctx) {

        UserGameCommand command = new Gson().fromJson(ctx.message(), UserGameCommand.class);

        System.out.println("Command: " + command.getCommandType());

        switch (command.getCommandType()) {
            case CONNECT -> connect(
                    command.getAuthToken(),
                    command.getGameID(),
                    ctx
            );
            case MAKE_MOVE -> makeMove(
                    new Gson().fromJson(ctx.message(), MakeMoveCommand.class),
                    ctx
            );
            case LEAVE -> leave(
                    command.getAuthToken(),
                    command.getGameID(),
                    ctx
            );
            case RESIGN -> resign(
                    command.getAuthToken(),
                    command.getGameID(),
                    ctx);
        }
    }

    private void onClose(WsCloseContext ctx) {System.out.println("Connection closed");}
    
    private void connect(String authToken, int gameID, WsMessageContext ctx) {
        try {

            GameData game = service.serviceGameDAO.getGame(gameID);
            if (game == null) {throw new DataAccessException("");}
            String username = service.serviceAuthDAO.verifyAuth(authToken);

            if (username == null) {
                throw new DataAccessException("");
            }
            ChessGame.TeamColor color;

            if (Objects.equals(game.whiteUsername(), username)) {color = WHITE;}
            else if (Objects.equals(game.blackUsername(), username)) {color = BLACK;}
            else {color = null;}

            try {
                game = service.serviceGameDAO.getGame(gameID);
                if (game == null) {
                    throw new DataAccessException("");
                }

                for (Session session : mapper.getSessions(gameID)) {
                    try {
                        contentNotifier(username, color, session);

                    } catch (IOException _) {
                    }
                }

                System.out.println("successful join");
                mapper.add(gameID, ctx.session);
                ctx.send(new Gson().toJson(new GameMessage(game)));
            } catch (DataAccessException _) {
                ctx.send(new Gson().toJson(new ErrorMessage("error: invalid game")));
            }
            } catch(DataAccessException _){
                ctx.send(new Gson().toJson(new ErrorMessage("error: not authenticated")));
            }

    }

    private void contentNotifier(String username, ChessGame.TeamColor color, Session session) throws IOException {
        String content;
        if (color != null) {

            content = username + " joined the game as " + color;
        } else {
            content = username + " joined the game as observer";
        }
        session.getRemote().sendString(
                new Gson().toJson(new NotificationMessage(content))
        );
    }

    private void leave(String authToken, int gameID, WsMessageContext ctx) {
        mapper.remove(ctx.session);

        try {
            String username = service.serviceAuthDAO.verifyAuth(authToken);
            GameData game = service.serviceGameDAO.getGame(gameID);
            String white = game.whiteUsername();
            String black = game.blackUsername();

            ChessGame.TeamColor color;

            if (Objects.equals(game.whiteUsername(), username)) {color = WHITE;}
            else if (Objects.equals(game.blackUsername(), username)) {color = BLACK;}
            else {color = null;}

            if (color == WHITE) {
                white = null;
            } else {
                black = null;
            }

            service.serviceGameDAO.updateGame(new GameData(gameID, white, black, game.gameName(), game.game()));
            System.out.println("successful leave");

            for (Session session : mapper.getSessions(gameID)) {
                try {
                    String content;
                    content = username + " (" + color + ") left the game";
                    session.getRemote().sendString(
                            new Gson().toJson(new NotificationMessage(content))
                    );
                } catch (IOException _) {}
            }

        } catch (DataAccessException _) {
            ctx.send(new Gson().toJson(new ErrorMessage("error: failed to leave")));
        }

    }

    private void resign(String authToken, int gameID, WsMessageContext ctx) {

        try {
            String username = service.serviceAuthDAO.verifyAuth(authToken);
            if (username == null) {throw new DataAccessException("");}
            GameData game = service.serviceGameDAO.getGame(gameID);

            ChessGame.TeamColor color;

            if (Objects.equals(game.whiteUsername(), username)) {color = WHITE;}
            else if (Objects.equals(game.blackUsername(), username)) {color = BLACK;}
            else {color = null;}

            if (!Objects.equals(username, game.whiteUsername()) && !Objects.equals(username, game.blackUsername())) {
                throw new DataAccessException("not playing");
            }

            if (!game.game().isGameOn()) {
                throw new DataAccessException("game already over");
            }

            game.game().setGameOn(false);
            service.serviceGameDAO.updateGame(game);
            System.out.println("successful resign");

            for (Session session : mapper.getSessions(gameID)) {
                try {
                    String content;
                    content = username + " (" + color + ") resigned";
                    session.getRemote().sendString(
                            new Gson().toJson(new NotificationMessage(content))
                    );
                } catch (IOException _) {}
            }

        } catch (DataAccessException e) {
            ctx.send(new Gson().toJson(new ErrorMessage("error: failed to resign - " + e.getMessage())));
        }
    }
    
    private void makeMove(MakeMoveCommand command, WsMessageContext ctx) {
        String authToken = command.getAuthToken();
        int gameID = command.getGameID();
        ChessPosition position = command.move.getStartPosition();
        ChessMove move = command.move;

        try {
            String username = service.serviceAuthDAO.verifyAuth(authToken);
            GameData game = service.serviceGameDAO.getGame(gameID);

            ChessGame.TeamColor color = game.game().getBoard().getPiece(position).getTeamColor();

            if (!Objects.equals(username, game.whiteUsername()) && !Objects.equals(username, game.blackUsername())) {
                throw new DataAccessException("not playing");
            }

            if ((!Objects.equals(username, game.whiteUsername()) && game.game().getTeamTurn() == WHITE) ||
                    (!Objects.equals(username, game.blackUsername()) && game.game().getTeamTurn() == BLACK)) {
                throw new DataAccessException("you can't move the other player's pieces");
            }

            if (!game.game().isGameOn()) {throw new DataAccessException("game already over");}
            if (game.game().getTeamTurn() != color) {throw new DataAccessException("not your turn");}

            try {
                game.game().makeMove(move);
                if (color == WHITE) {game.game().setTeamTurn(BLACK);}
                else {game.game().setTeamTurn(WHITE);}
                service.serviceGameDAO.updateGame(game);
                System.out.println("successful move");

                String stateContent = "";

                for (ChessGame.TeamColor checkColor : List.of(WHITE, BLACK)) {
                    if (game.game().isInCheckmate(checkColor)) {
                        stateContent = username + "(" + checkColor + ")" + " checkmated";
                        game.game().setGameOn(false);
                        service.serviceGameDAO.updateGame(game);
                    }
                    if (game.game().isInStalemate(checkColor)) {
                        stateContent = username + "(" + checkColor + ")" + " stalemated";
                        game.game().setGameOn(false);
                        service.serviceGameDAO.updateGame(game);
                    }
                    if (game.game().isInCheck(checkColor)) {
                        stateContent = username + "(" + checkColor + ")" + " in check";
                    }
                }

                for (Session session : mapper.getSessions(gameID)) {
                    try {
                        session.getRemote().sendString(
                                new Gson().toJson(new GameMessage(game))
                        );
                        String content;
                        content = username + " (" + color + ") moved " + move.toString();
                        stateContentNotifier(session, ctx, content, stateContent);

                    } catch (IOException _) {}
                }

            } catch (InvalidMoveException e) {
                throw new DataAccessException(e.getMessage());
            }


        } catch (DataAccessException e) {
            ctx.send(new Gson().toJson(new ErrorMessage("error: failed to make move - " + e.getMessage())));
        }
    }

    private void stateContentNotifier(Session session, WsMessageContext ctx, String content, String stateContent) throws IOException {
        if (session != ctx.session) {
            session.getRemote().sendString(
                    new Gson().toJson(new NotificationMessage(content))
            );
        }

        if (!stateContent.isEmpty()) {
            session.getRemote().sendString(
                    new Gson().toJson(new NotificationMessage(stateContent))
            );
        }
    }


    private void joinGame(Context ctx) {
        String authToken = ctx.header("authorization");
        Map<String, String> bodyString = new Gson().fromJson(ctx.body(), Map.class);
        try {
            ChessGame.TeamColor color = ChessGame.TeamColor.valueOf(bodyString.get("playerColor"));
            Map<String, Double> bodyDouble = new Gson().fromJson(ctx.body(), Map.class);
            int gameID = bodyDouble.get("gameID").intValue();

            ServiceResponse response = service.joinGame(authToken, color, gameID);
            ctx.status(Integer.parseInt(response.get("status code"))).result(new Gson().toJson(response.body));
        }
        catch (Exception e) {
            ctx.status(400).result(new Gson().toJson(new ServiceResponse("message:Error bad request").body));
        }

    }

    private void createGame(Context ctx) {
        String authToken = ctx.header("authorization");
        Map<String, String> body = new Gson().fromJson(ctx.body(), Map.class);
        String gameName = body.get("gameName");

        ServiceResponse response = service.createGame(authToken, gameName);
        ctx.status(Integer.parseInt(response.get("status code"))).result(new Gson().toJson(response.body));
    }

    private void listGames(Context ctx) {
        String authToken = ctx.header("authorization");
        ServiceResponse response = service.listGames(authToken);

        if (Objects.equals(response.get("status code"), "500")) {
            ServiceResponse serverResponse = new ServiceResponse("message:Error: internal server error");
            ctx.status(500).result(new Gson().toJson(serverResponse.body));
        } else if (Objects.equals(response.get("status code"), "200")) {
            ArrayList<GameData> gamesList = new Gson().fromJson(response.get("games"), ArrayList.class);
            Map<String, ArrayList<GameData>> gamesMap = Map.of("games", gamesList);

            ctx.status(Integer.parseInt(response.get("status code"))).result(new Gson().toJson(gamesMap));
        } else {
            ServiceResponse serverResponse = new ServiceResponse("message:Error: unauthorized");
            ctx.status(401).result(new Gson().toJson(serverResponse.body));
        }
    }

    private void logout(Context ctx) {
        String authToken = ctx.header("authorization");
        ServiceResponse response = service.logout(authToken);
        ctx.status(Integer.parseInt(response.get("status code"))).result(new Gson().toJson(response.body));
    }

    private void login(Context ctx) {
        UserData user = new Gson().fromJson(ctx.body(), UserData.class);
        ServiceResponse response = service.login(user);
        ctx.status(Integer.parseInt(response.get("status code"))).result(new Gson().toJson(response.body));
    }

    private void register(Context ctx) {
        UserData user = new Gson().fromJson(ctx.body(), UserData.class);
        ServiceResponse response = service.register(user);
        ctx.status(Integer.parseInt(response.get("status code"))).result(new Gson().toJson(response.body));
    }

    private void clear(Context ctx) {
        ServiceResponse response = service.clear();
        ctx.status(Integer.parseInt(response.get("status code"))).result(new Gson().toJson(response.body));
    }

    public int run(int desiredPort) {
        javalin.start(desiredPort);
        return javalin.port();
    }

    public void stop() {
        javalin.stop();
    }
    
    
}
