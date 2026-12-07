package client.websocket;

//import remote.NotificationObserver;
//import webSocketMessages.Action;
//import webSocketMessages.Notification;

import chess.ChessPiece;
import client.ChessClient;
import com.google.gson.Gson;
import jakarta.websocket.*;
import org.eclipse.jetty.websocket.api.annotations.OnWebSocketMessage;
import websocket.commands.UserGameCommand;
import websocket.messages.ServerMessage;

import java.io.IOException;
import java.net.URI;

import static websocket.messages.ServerMessage.ServerMessageType.*;

public class WebSocketManager extends Endpoint {

    private Session session;
    private ChessClient client;

    public WebSocketManager(ChessClient client) throws DeploymentException, IOException {
        this.client = client;
        connectToServer();
    }

    private void connectToServer() throws DeploymentException, IOException {
        session = ContainerProvider.getWebSocketContainer().connectToServer(
                this,
                ClientEndpointConfig.Builder.create().build(),
                URI.create("ws://localhost:8080/ws"));
    }

    public void send(UserGameCommand command) throws IOException {
        String json = new Gson().toJson(command);

        session.getBasicRemote().sendText(json);
    }

    @Override
    public void onOpen(Session session, EndpointConfig endpointConfig) {
        session.addMessageHandler(String.class, this::onMessage);
    }

    public void onMessage(String message) {
        ServerMessage serverMessage = new Gson().fromJson(message, ServerMessage.class);
        switch (serverMessage.getServerMessageType()) {
            case LOAD_GAME -> client.loadGame(message);
            case NOTIFICATION -> client.notification(message);
            case ERROR -> client.error(message);
        }
//        ServerMessage serverMessage = new Gson().fromJson(message, ServerMessage.class);
//        client.receiveMessage(serverMessage);
    }
}
