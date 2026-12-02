package server;

import chess.ChessGame;
import com.google.gson.Gson;
import io.javalin.*;
import io.javalin.http.Context;
import io.javalin.websocket.WsCloseContext;
import io.javalin.websocket.WsConnectContext;
import io.javalin.websocket.WsMessageContext;
import model.GameData;
import model.UserData;
import org.jetbrains.annotations.NotNull;
import service.Service;
import service.ServiceResponse;

import java.util.ArrayList;
import java.util.Map;
import java.util.Objects;

public class Server {

    private final Javalin javalin;
    
    private Service service;

    public Server() {

        this.service = new Service("SQL");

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
//                    ws.onConnect(ctx -> System.out.println("WebSocket active"));
//                    ws.onMessage(ctx -> System.out.println(ctx.message()));
//                    ws.onClose(ctx -> System.out.println("WebSocket closed"));
                });

                ;
    }

    private void onClose(WsCloseContext ctx) {

    }

    private void onMessage(WsMessageContext ctx) {

    }

    private void onConnect(WsConnectContext ctx) {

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
