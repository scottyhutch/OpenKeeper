/* Copyright (C) 2026 OpenKeeper, licensed under GPL-3.0-or-later. */
package toniarts.openkeeper.game.component;

import com.simsilica.es.EntityComponent;

/** Coherent authoritative presentation publication. Treat fields as read-only. */
public final class CreatureMotion implements EntityComponent {
    public double time, interval;
    public long epoch, sequence;
    public float x, y, z, yaw;
    public CreatureViewState request;
    public com.simsilica.es.EntityId hauler;
    public boolean immediate;
    /** The walk isn't repeated any more, the creature is about to arrive */
    public boolean walkEnding;

    public CreatureMotion() { }
    public CreatureMotion(double time, double interval, long sequence, Position position,
                          CreatureViewState request, boolean immediate) {
        this.time = time; this.interval = interval; this.sequence = sequence; this.epoch = position.motionEpoch;
        this.x = position.position.x; this.y = position.position.y; this.z = position.position.z; this.yaw = position.rotation;
        this.request = new CreatureViewState(request.creatureId, request.stateStartTime, request.state, request.sequence);
        this.immediate = immediate;
    }

    /** The same motion at another height, for drawing it on the floor of its place */
    public CreatureMotion withHeight(float height) {
        CreatureMotion result = new CreatureMotion();
        result.time = time; result.interval = interval; result.epoch = epoch; result.sequence = sequence;
        result.x = x; result.y = height; result.z = z; result.yaw = yaw;
        result.request = request; result.hauler = hauler; result.immediate = immediate; result.walkEnding = walkEnding;
        return result;
    }
}
