package com.dsp2.genshinerc.common.world.entity.combat;

import com.dsp2.genshinerc.common.core.element.FrozenControl;

public final class TacticMachine {
    private final TacticGraph graph;
    private String cursor;
    private String entry;
    private float clock;
    private boolean running;
    private boolean connected;

    public TacticMachine(TacticGraph graph) {
        this.graph = graph;
    }

    public void enter(String id) {
        entry = id;
        snapTo(id);
        running = true;
    }

    public void snapTo(String id) {
        cursor = id;
        clock = 0f;
        connected = false;
    }

    public void update(CombatAvatar<?> avatar, FightContext context) {
        if (!running || cursor == null) return;
        if (FrozenControl.locked(avatar.getOriginal())) {
            snapTo(entry);
            context.stageTime = 0f;
            context.connected = false;
            return;
        }

        TacticStep step = graph.lookup(cursor);
        if (step == null) {
            running = false;
            return;
        }

        context.stageTime = clock;
        context.connected = connected;
        if (clock == 0f) step.launch(avatar);
        clock += 0.05f;
        if (clock < step.duration()) return;

        String next = graph.selectNext(cursor, context);
        if (next == null || graph.lookup(next) == null) {
            running = false;
            return;
        }
        snapTo(next);
    }

    public void recordConnect() {
        connected = true;
    }

    public void halt() {
        running = false;
    }

    public boolean active() {
        return running;
    }

    public String position() {
        return cursor;
    }
}
