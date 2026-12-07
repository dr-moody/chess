package server;



import org.eclipse.jetty.websocket.api.Session;

import java.util.HashMap;
import java.util.HashSet;

public class SessionMapper {

    private final HashMap<Integer, HashSet<Session>> sessionMap = new HashMap<>();

    public void add(int gameID, Session session) {
        sessionMap.computeIfAbsent(gameID, id -> new HashSet<>()).add(session);
    }

    public void remove(Session session) {

        for (int game : sessionMap.keySet()) {
            sessionMap.get(game).remove(session);

            if (sessionMap.get(game).isEmpty()) {
                sessionMap.remove(game);
            }
        }
    }

    public HashSet<Session> getSessions (int gameID) {
        if(sessionMap.containsKey(gameID)) {return sessionMap.get(gameID);}
        return new HashSet<>();
    }


}
