package com.pureneko.sfmwv;

import java.util.List;

public record SimulationFrame(String id, long tick, long nextTick, List<Line> lines, String error) {
    public record Port(long pos, String side) {}

    public record Move(
            Port from,
            Port to,
            String type,
            String resource,
            long amount,
            String sourceLabel,
            String targetLabel) {}

    public record Line(
            int number, String text, List<Move> moves, List<Port> highlights, String note) {
        public static final String DESTINATION_FULL = "simulation.destination_full";
    }

    public record Command(
            int menu, String token, String id, long tick, boolean pulse, Design design) {}
}
