package com.example.lumia.campus;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

public final class CampusGraph {

    public enum Type {
        LEVEL,
        RAMP,
        STAIRS,
        ELEVATOR,
        UNKNOWN
    }

    public static final class Edge {
        public final String from;
        public final String to;
        public final String note;

        public final double meters;
        public final Type type;

        public final boolean verified;
        public final boolean bidirectional;
        public final boolean open;

        public Edge(
                String from,
                String to,
                double meters,
                Type type,
                boolean verified,
                boolean bidirectional,
                boolean open,
                String note
        ) {
            if (from == null
                    || to == null
                    || from.trim().isEmpty()
                    || to.trim().isEmpty()
                    || from.trim().equals(to.trim())
                    || !Double.isFinite(meters)
                    || meters <= 0
                    || type == null
                    || (verified && type == Type.UNKNOWN)) {

                throw new IllegalArgumentException(
                        "Lối nối không hợp lệ"
                );
            }

            this.from = from.trim();
            this.to = to.trim();
            this.meters = meters;
            this.type = type;
            this.verified = verified;
            this.bidirectional = bidirectional;
            this.open = open;
            this.note = note == null ? "" : note;
        }

        private Edge reverse() {
            return new Edge(
                    to,
                    from,
                    meters,
                    type,
                    verified,
                    false,
                    open,
                    note.isEmpty()
                            ? ""
                            : "Đoạn đi ngược chiều; kiểm tra chỉ dẫn tại chỗ."
            );
        }
    }

    public static final class Route {
        public final List<Edge> edges;
        public final double meters;
        public final boolean verified;

        private Route(
                List<Edge> edges,
                double meters
        ) {
            this.edges = Collections.unmodifiableList(edges);
            this.meters = meters;

            boolean allVerified = true;

            for (Edge edge : edges) {
                allVerified &= edge.verified;
            }

            this.verified = allVerified;
        }
    }

    private static final class Candidate {
        final String node;
        final double distance;

        Candidate(String node, double distance) {
            this.node = node;
            this.distance = distance;
        }
    }

    public static Route shortest(
            List<Edge> edges,
            String start,
            String goal,
            boolean avoidStairs,
            boolean verifiedOnly
    ) {
        if (start == null
                || goal == null
                || start.trim().isEmpty()
                || goal.trim().isEmpty()) {

            throw new IllegalArgumentException(
                    "Thiếu điểm đầu hoặc điểm đến"
            );
        }

        if (start.equals(goal)) {
            return new Route(
                    new ArrayList<>(),
                    0
            );
        }

        Map<String, List<Edge>> graph =
                new HashMap<>();

        for (Edge edge : edges) {
            if (!edge.open) {
                continue;
            }

            if (verifiedOnly && !edge.verified) {
                continue;
            }

            if (avoidStairs
                    && (
                    edge.type == Type.STAIRS
                            || edge.type == Type.UNKNOWN
            )) {
                continue;
            }

            graph.computeIfAbsent(
                    edge.from,
                    key -> new ArrayList<>()
            ).add(edge);

            if (edge.bidirectional) {
                graph.computeIfAbsent(
                        edge.to,
                        key -> new ArrayList<>()
                ).add(edge.reverse());
            }
        }

        Map<String, Double> distances =
                new HashMap<>();

        Map<String, Edge> previous =
                new HashMap<>();

        PriorityQueue<Candidate> queue =
                new PriorityQueue<>(
                        Comparator.comparingDouble(
                                item -> item.distance
                        )
                );

        distances.put(start, 0.0);
        queue.add(new Candidate(start, 0));

        while (!queue.isEmpty()) {
            Candidate current = queue.remove();

            if (current.distance >
                    distances.getOrDefault(
                            current.node,
                            Double.POSITIVE_INFINITY
                    )) {
                continue;
            }

            if (current.node.equals(goal)) {
                List<Edge> path = new ArrayList<>();
                String node = goal;

                while (!node.equals(start)) {
                    Edge edge = previous.get(node);

                    path.add(edge);
                    node = edge.from;
                }

                Collections.reverse(path);

                return new Route(
                        path,
                        current.distance
                );
            }

            for (Edge edge : graph.getOrDefault(
                    current.node,
                    Collections.emptyList()
            )) {
                double next =
                        current.distance + edge.meters;

                if (next < distances.getOrDefault(
                        edge.to,
                        Double.POSITIVE_INFINITY
                )) {
                    distances.put(edge.to, next);
                    previous.put(edge.to, edge);

                    queue.add(
                            new Candidate(
                                    edge.to,
                                    next
                            )
                    );
                }
            }
        }

        return null;
    }
}