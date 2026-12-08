package client;

import chess.*;
import client.websocket.WebSocketManager;
import com.google.gson.Gson;
import com.google.gson.internal.Streams;
import exception.ResponseException;
import jakarta.websocket.DeploymentException;
import model.GameData;
import model.UserData;
import websocket.commands.MakeMoveCommand;
import websocket.commands.UserGameCommand;
import websocket.messages.ErrorMessage;
import websocket.messages.GameMessage;
import websocket.messages.NotificationMessage;
import websocket.messages.ServerMessage;

import java.io.IOException;
import java.util.*;

import static chess.ChessGame.TeamColor.BLACK;
import static chess.ChessGame.TeamColor.WHITE;
import static chess.ChessPiece.PieceType.*;
import static client.State.*;
import static ui.EscapeSequences.*;

public class ChessClient {
    private State state = SIGNEDOUT;
    private String auth;
    private String user;
    private boolean inGame = false;
    private GameData localGame;
    private ChessGame.TeamColor localColor;
    
    private ServerFacade facade;

    private Scanner scanner;

    public ChessClient (String serverUrl) {
        facade = new ServerFacade(serverUrl);
        try {
            socket = new WebSocketManager(this);
        } catch (Exception _) {
            System.out.println("Connection issue");
        }
    }
    private WebSocketManager socket;

    public void run() {
        System.out.println(" Welcome to the chess experience you've always dreamed of. Sign in to start.");
        System.out.print(help());

        scanner = new Scanner(System.in);
        var result = "";

        while (!result.equals("quit")) {
            printPrompt();
            String line = scanner.nextLine();

            result = eval(line);
            if (!result.equals("quit")) {System.out.println(result);}

        }
    }

    private void printPrompt() {
        System.out.print(RESET + "\n" + GREEN + ">>> " + RESET);
    }

    private String eval(String line) {
        try {

            String cmd = line;
            if (state == SIGNEDOUT) {
                return switch (cmd) {
                    case "login" -> login();
                    case "register" -> register();
                    case "quit" -> "quit";
                    default -> help();
                };
            } else if (inGame == false) {
                return switch (cmd) {
                    case "logout" -> logout();
                    case "create game" -> createGame();
                    case "list games" -> listGame();
                    case "play game" -> playGame();
                    case "observe game" -> observeGame();
                    case "quit" -> "quit";
                    default -> help();
                };
            } else {
                return switch (cmd) {
                    case "redraw" -> drawBoard(localGame.game(), localColor, null);
                    case "leave" -> leave();
                    case "make move" -> makeMove();
                    case "resign" -> resign();
                    case "highlight" -> highlight();
                    default -> help();
                };
            }
        } catch (Throwable ex) {
            return "error: " + ex.getMessage();
        }
    }

    private String makeMove() {
        boolean validMove = false;
        ChessMove move;

        while (!validMove) {
            System.out.println("First square:");
            ChessPosition start = parse();
            System.out.println("Second square:");
            ChessPosition end = parse();

            ChessPiece.PieceType promotion = null;

            try {
                if (localGame.game().getBoard().getPiece(start).getPieceType() == ChessPiece.PieceType.PAWN &&
                        ((end.getRow() == 7 && localColor == WHITE) || (end.getRow() == 0 && localColor == BLACK))) {

                    while (promotion == null) {
                        System.out.println("What would you like to promote to?");
                        System.out.println("Please enter q, r, b or n");
                        String input = scanner.nextLine();

                        promotion = switch (input) {
                            case "q" -> QUEEN;
                            case "r" -> ROOK;
                            case "b" -> BISHOP;
                            case "n" -> KNIGHT;
                            default -> null;
                        };

                        if (promotion == null) {
                            System.out.println("Invalid selection");
                        }
                    }
                }
            } catch (Exception _) {}

            move = new ChessMove(start, end, promotion);

            try {
                if (localGame.game().validMoves(start).contains(move)) {
                    validMove = true;
                } else {System.out.println("Invalid move");}
            } catch (Exception _) {
                System.out.println("Invalid move");
            }


            try {
                socket.connectToServer();
                socket.send(new MakeMoveCommand(auth, localGame.gameID(), move));
                localGame.game().makeMove(move);

                return "Successfully moved";


            } catch (Exception e) {
                return "Error moving - " + e.getMessage();

            }
        }

        return "Error moving";



    }

    private ChessPosition parse() {
        int col = 0, row = 0;
        String pieceSquare = "";

        while (row == 0 && col == 0 && pieceSquare.length() != 2) {

            System.out.println("Please enter a square i.e. (e4)");
            pieceSquare = scanner.nextLine();

            if (pieceSquare.length() == 2) {
                row = Integer.parseInt(pieceSquare.substring(1));
                col = switch (pieceSquare.substring(0, 1)) {
                    case "a" -> 1;
                    case "b" -> 2;
                    case "c" -> 3;
                    case "d" -> 4;
                    case "e" -> 5;
                    case "f" -> 6;
                    case "g" -> 7;
                    case "h" -> 8;
                    default -> 0;
                };
            }

            if (0 <= row && row <=7 && col != 0) {
                return new ChessPosition(row, col);
            }
            System.out.println("Invalid square");
        }
        return null;
    }

    private String highlight() {

        drawBoard(localGame.game(), localColor, parse());

        return "Squares highlighted";
    }

    private String resign() {
        System.out.println("Type 'y' to confirm resignation.");
        String confirmation = scanner.nextLine();

        if (!Objects.equals(confirmation, "y")) {return "Skipped resignation";}

        try {
            socket.connectToServer();
            socket.send(new UserGameCommand(UserGameCommand.CommandType.RESIGN, auth, localGame.gameID()));
        } catch (Exception e) {
            return "Error resigning: " + e.getMessage();
        }

        return "Successfully resigned. Good game.";
    }

    private String leave() {
        try {
            socket.connectToServer();
            socket.send(new UserGameCommand(UserGameCommand.CommandType.LEAVE, auth, localGame.gameID()));
        } catch (Exception e) {
            return "Error leaving: " + e.getMessage();
        }

        localGame = null;
        localColor = null;
        inGame = false;

        return "Successfully left the game";
    }

    private String login() throws ResponseException {
        System.out.println("Please enter your username");
        String username = scanner.nextLine();
        System.out.println("Please enter your password");
        String password = scanner.nextLine();

        if (!username.isEmpty() || !password.isEmpty()) {
            auth = facade.login(new UserData(username, password, null));
            state = SIGNEDIN;
            user = username;
            return "Successfully logged in";
        }

        return "empty credentials not permitted";

    }

    private String register() throws ResponseException {
        System.out.println("Please enter your username");
        String username = scanner.nextLine();
        System.out.println("Please enter your password");
        String password = scanner.nextLine();
        System.out.println("Please enter your email");
        String email = scanner.nextLine();

        if (!username.isEmpty() || !password.isEmpty() || !email.isEmpty()) {
            auth = facade.register(new UserData(username, password, email));
            state = SIGNEDIN;
            user = username;
            return "Successfully registered and signed in";
        }

        return "empty credentials not permitted";


    }

    private String createGame() throws ResponseException {
        System.out.println("Please enter a game name");
        String gameName = scanner.nextLine();

        facade.createGame(gameName, auth);
        return "Successfully created game";
    }

    private String logout() throws ResponseException {
        facade.logout(auth);
        auth = "";
        state = SIGNEDOUT;
        user = null;

        return "Logged out";
    }

    private String listGame() throws ResponseException {
        StringBuilder gameString = new StringBuilder();
        ArrayList<GameData> gamesList = facade.listGames(auth);
        for (int i = 1; i <= gamesList.size(); i++) {
            GameData game = gamesList.get(i - 1);
            gameString
                    .append("id: ")
                    .append(i)
                    .append(", game name: ")
                    .append(game.gameName())
                    .append(", white: ")
                    .append(game.whiteUsername())
                    .append(", black: ")
                    .append(game.blackUsername())
                    .append("\n");
        }
        return gameString.toString();
    }

    private String playGame() throws ResponseException {
        ArrayList<Integer> gameNums = getGameNum();
        int gameID = gameNums.get(0);
        int gameNum = gameNums.get(1);

        String colorText = "";
        boolean triedYet = false;
        while (colorText.isEmpty() || (colorText.toLowerCase(Locale.ROOT).charAt(0) != 'w' &&
                colorText.toLowerCase(Locale.ROOT).charAt(0) != 'b')) {
            if (triedYet) {System.out.println("Invalid, please try again.");}
            System.out.println("Would you like to play white or black? (w/b)");
            colorText = scanner.nextLine();
            triedYet = true;
        }
        ChessGame.TeamColor color = colorText.equals("w") ? WHITE : BLACK;
         if (facade.joinGame(gameID, color, auth)) {
             localGame = facade.listGames(auth).get(gameNum - 1);
             localColor = color;
             inGame = true;
             try {
                 socket.connectToServer();
                 socket.send(new UserGameCommand(UserGameCommand.CommandType.CONNECT, auth, gameID));
             } catch (Exception e) {System.out.println("Connection error: " + e.getMessage());}
             return drawBoard(localGame.game(), localColor, null);
         }
         else {
             return "error: color already taken";
         }
    }

    private String observeGame() throws ResponseException {
        ArrayList<Integer> gameNums = getGameNum();
        int gameID = gameNums.get(0);
        int gameNum = gameNums.get(1);

        facade.joinGame(gameID, null, auth);

        localGame = facade.listGames(auth).get(gameNum - 1);
        localColor = WHITE;
        inGame = true;

        try {
            socket.send(new UserGameCommand(UserGameCommand.CommandType.CONNECT, auth, gameID));
        } catch (Exception e) {System.out.println("Connection error: " + e.getMessage());}

        return drawBoard(localGame.game(), localColor, null);
    }

    private String help() {
        if (state == SIGNEDOUT) {
            return """
                    - help
                    - quit
                    - login
                    - register
                    """;
        } else if (!inGame) {
            return """
                    - help
                    - logout
                    - create game
                    - list games
                    - play game
                    - observe game
                    - quit
                    """;
        } else {
            return """
                    - redraw
                    - leave
                    - make move
                    - resign
                    - highlight
                    """;
        }
    }

    private ArrayList<Integer> getGameNum () throws ResponseException {
        int gameID;
        int gameNum;
        while (true) {
            try {
                System.out.println("Please enter a game number");
                gameNum = Integer.parseInt(scanner.nextLine());
                ArrayList<GameData> gamesList = facade.listGames(auth);
                gameID = gamesList.get(gameNum - 1).gameID();
                break;
            } catch (Throwable _) {
                System.out.println("Invalid game number, please choose one from below");
                System.out.println(listGame());
            }
        }
        return new ArrayList<>(List.of(gameID, gameNum));
    }

    private String drawBoard(ChessGame game, ChessGame.TeamColor color, ChessPosition square) {
        ChessBoard gameBoard = game.getBoard();
        ChessPiece[][] board = gameBoard.board();

        StringBuilder boardString = new StringBuilder();

        HashSet<ChessPosition> validSquares = new HashSet<>();

        if (square != null) {
            HashSet<ChessMove> validMoves = game.validMoves(square);
            for (ChessMove move : validMoves) {
                validSquares.add(move.getEndPosition());
            }
        }

        if (color == WHITE || color == null) {
            // Need to iter through the rows backwards so it doesn't print upsidedown
            for (int i = board.length - 1; i >= 0; i--) {
                boardString.append(SET_BG_COLOR_BLACK + " " + (i + 1) + " " + RESET);
                for (int j = 0 ; j < Arrays.copyOfRange(board[i], 0, 8).length; j++) {
                    boolean highlighted = false;
                    if (validSquares.contains(new ChessPosition(i, j))) {highlighted = true;}
                    boardString.append(drawSquare(board, i, j, highlighted));
                }
                boardString.append("\n");
            }
            boardString.append("   ");
            for (int k = 1; k <= 8; k++) {
                boardString.append(SET_BG_COLOR_BLACK + " " + numToAlph(k) + " " + RESET);
            }
        } else {
            for (int i = 0; i < board.length; i++) {
                boardString.append(SET_BG_COLOR_BLACK + " " + (i + 1) + " " + RESET);
                for (int j = Arrays.copyOfRange(board[i], 0, 8).length - 1; j >= 0 ; j--) {
                    boolean highlighted = false;
                    if (validSquares.contains(new ChessPosition(i, j))) {highlighted = true;}
                    boardString.append(drawSquare(board, i, j, highlighted));
                }
                boardString.append("\n");
            }
            boardString.append("   ");
            for (int k = 8; k >= 1; k--) {
                boardString.append(SET_BG_COLOR_BLACK + " " + numToAlph(k) + " " + RESET);
            }
        }

        return boardString.toString();
    }

    private String numToAlph(int k) {
        return switch (k) {
            case 1 -> "a";
            case 2 -> "b";
            case 3 -> "c";
            case 4 -> "d";
            case 5 -> "e";
            case 6 -> "f";
            case 7 -> "g";
            case 8 -> "h";
            default -> "null";
        };
    }

    private String drawSquare(ChessPiece[][] board, int i, int j, boolean highlighted) {
        StringBuilder squareString = new StringBuilder();
        ChessPiece square =  Arrays.copyOfRange(board[i], 0, 8)[j];
        String squareColor = ((i + j) % 2 == 0) ? SET_BG_COLOR_DARK_GREEN : SET_BG_COLOR_LIGHT_GREY;
        if (highlighted) {squareColor = SET_BG_COLOR_MAGENTA;}
        squareString.append(squareColor);
        if (square != null) {
            String pieceColor = (square.getTeamColor() == WHITE) ? SET_TEXT_COLOR_WHITE : SET_TEXT_COLOR_BLACK;
            squareString.append(pieceColor);
            squareString.append(" ").append(square.toString()).append(" ");
        } else {
            squareString.append("   ");
        }
        squareString.append(RESET);

        return squareString.toString();
    }
    

    public void loadGame(String message) {
        System.out.println("game loaded");
        GameMessage gameMessage = new Gson().fromJson(message, GameMessage.class);
        localGame = gameMessage.game;

        drawBoard(localGame.game(), localColor, null);
    }

    public void notification(String message) {
        NotificationMessage notificationMessage = new Gson().fromJson(message, NotificationMessage.class);
        System.out.println(notificationMessage.message + "\n");
        printPrompt();

    }

    public void error(String message) {
        ErrorMessage errorMessage = new Gson().fromJson(message, ErrorMessage.class);
        System.out.println(SET_TEXT_COLOR_RED + errorMessage.errorMessage + RESET);
    }
}
