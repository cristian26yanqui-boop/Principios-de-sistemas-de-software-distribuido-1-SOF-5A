package sdgt.node;

import com.google.protobuf.Empty;
import io.grpc.stub.StreamObserver;
import service.LeaderboardEntry;
import service.LeaderboardRes;
import service.PlayReq;
import service.PlayRes;
import service.RockPaperScissorsGrpc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Servicio RockPaperScissors (rockpaperscissors.proto) con marcador por jugador. */
public class RockPaperScissorsImpl extends RockPaperScissorsGrpc.RockPaperScissorsImplBase {
    private final Node node;
    private final Random random = new Random();
    private final Map<String, int[]> stats = new HashMap<>(); // [wins, losses]

    public RockPaperScissorsImpl(Node node) {
        this.node = node;
    }

    @Override
    public synchronized void play(PlayReq req, StreamObserver<PlayRes> responseObserver) {
        node.maybeSimulateDelay("RockPaperScissors/play");
        String player = req.getName() == null ? "" : req.getName().trim();
        PlayReq.Played userMove = req.getPlay();
        System.out.println("[" + node.getNodeLabel() + "] RockPaperScissors/play -> " + player + " (" + userMove + ")");

        PlayRes.Builder res = PlayRes.newBuilder();
        if (player.isEmpty()) {
            res.setIsSuccess(false).setError("El nombre del jugador no puede estar vacio.");
        } else if (userMove == PlayReq.Played.UNRECOGNIZED) {
            res.setIsSuccess(false).setError("Jugada invalida. Use ROCK, PAPER o SCISSORS.");
        } else {
            PlayReq.Played[] moves = { PlayReq.Played.ROCK, PlayReq.Played.PAPER, PlayReq.Played.SCISSORS };
            PlayReq.Played cpuMove = moves[random.nextInt(moves.length)];
            int[] rec = stats.computeIfAbsent(player, k -> new int[2]);

            if (userMove == cpuMove) {
                res.setIsSuccess(true).setWin(false)
                        .setMessage("Empate: ambos eligieron " + cpuMove + " (atendido por " + node.getNodeLabel() + ").");
            } else {
                boolean win = (userMove == PlayReq.Played.ROCK && cpuMove == PlayReq.Played.SCISSORS)
                        || (userMove == PlayReq.Played.PAPER && cpuMove == PlayReq.Played.ROCK)
                        || (userMove == PlayReq.Played.SCISSORS && cpuMove == PlayReq.Played.PAPER);
                if (win) rec[0]++; else rec[1]++;
                res.setIsSuccess(true).setWin(win)
                        .setMessage("Servidor jugo " + cpuMove + ", tu jugaste " + userMove + ": "
                                + (win ? "GANASTE!" : "perdiste.") + " (nodo: " + node.getNodeLabel() + ")");
            }
        }
        responseObserver.onNext(res.build());
        responseObserver.onCompleted();
    }

    @Override
    public synchronized void leaderboard(Empty req, StreamObserver<LeaderboardRes> responseObserver) {
        node.maybeSimulateDelay("RockPaperScissors/leaderboard");
        System.out.println("[" + node.getNodeLabel() + "] RockPaperScissors/leaderboard");
        List<Map.Entry<String, int[]>> sorted = new ArrayList<>(stats.entrySet());
        sorted.sort(Comparator
                .comparingInt((Map.Entry<String, int[]> e) -> e.getValue()[0]).reversed()
                .thenComparingInt(e -> e.getValue()[1])
                .thenComparing(Map.Entry::getKey));

        LeaderboardRes.Builder res = LeaderboardRes.newBuilder().setIsSuccess(true);
        int rank = 1;
        for (Map.Entry<String, int[]> e : sorted) {
            res.addLeaderboard(LeaderboardEntry.newBuilder()
                    .setName(e.getKey())
                    .setRank(rank++)
                    .setWins(e.getValue()[0])
                    .setLost(e.getValue()[1])
                    .build());
        }
        responseObserver.onNext(res.build());
        responseObserver.onCompleted();
    }
}
