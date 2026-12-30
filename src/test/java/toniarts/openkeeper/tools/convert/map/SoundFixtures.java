package toniarts.openkeeper.tools.convert.map;

import java.util.EnumSet;

/**
 * Builds map data fixtures with a sound category for tests. Lives in the map package because the setters are
 * {@code protected} (parser-only).
 */
public final class SoundFixtures {

    private SoundFixtures() {
    }

    public static Creature creature(short id, String soundCategory) {
        Creature creature = new Creature();
        creature.setCreatureId(id);
        creature.setSoundCategory(soundCategory);
        return creature;
    }

    public static GameObject object(String soundCategory) {
        GameObject object = new GameObject();
        object.setSoundCategory(soundCategory);
        return object;
    }

    public static Shot shot(String soundCategory) {
        Shot shot = new Shot();
        shot.setSoundCategory(soundCategory);
        return shot;
    }

    public static Creature creature(String soundCategory) {
        Creature creature = new Creature();
        creature.setSoundCategory(soundCategory);
        return creature;
    }

    public static Creature flyer(short id, String soundCategory) {
        Creature creature = creature(soundCategory);
        creature.setCreatureId(id);
        creature.setFlags(java.util.EnumSet.of(Creature.CreatureFlag.CAN_FLY));
        return creature;
    }

    public static Creature imp() {
        Creature imp = CreatureSleepFixtures.worker();
        imp.setDeathEffectId(226);
        return imp;
    }

    public static Creature jack() {
        return creatureWithoutBody("JACK_BANK", 0);
    }

    public static Creature creatureWithoutBody(String soundCategory, int deathEffectId) {
        Creature creature = creature(soundCategory);
        creature.setFlags(java.util.EnumSet.noneOf(Creature.CreatureFlag.class));
        creature.setDeathEffectId(deathEffectId);
        return creature;
    }

    public static Shot jackExplosion() {
        Shot shot = shot(Shot.ProcessType.NONE, "");
        shot.setCreationEffectId(367);
        return shot;
    }

    public static GameLevel level(String soundCategory) {
        GameLevel level = new GameLevel();
        level.setSoundCategory(soundCategory);
        return level;
    }

    public static Creature animatedCreature(String soundCategory, Creature.AnimationType animation, ArtResource art) {
        Creature creature = creature(soundCategory);
        creature.setFlags(java.util.EnumSet.noneOf(Creature.CreatureFlag.class));
        creature.setAnimation(animation, art);
        return creature;
    }

    public static Creature creature(String soundCategory, short unhappyThreshold) {
        Creature creature = creature(soundCategory);
        creature.setFlags(EnumSet.noneOf(Creature.CreatureFlag.class));
        creature.getAttributes().setUnhappyThreshold(unhappyThreshold);
        return creature;
    }

    public static Room room(String soundCategory) {
        Room room = new Room();
        room.setSoundCategory(soundCategory);
        return room;
    }

    public static KeeperSpell keeperSpell(String soundCategory) {
        KeeperSpell spell = new KeeperSpell();
        spell.setSoundCategory(soundCategory);
        return spell;
    }

    public static Trap trap(String soundCategory) {
        Trap trap = new Trap();
        trap.setSoundCategory(soundCategory);
        return trap;
    }

    public static Terrain terrain(String soundCategory) {
        Terrain terrain = new Terrain();
        terrain.setSoundCategory(soundCategory);
        return terrain;
    }

    public static Shot shot(Shot.ProcessType processType, String soundCategory) {
        Shot shot = new Shot();
        shot.setProcessType(processType);
        shot.setSoundCategory(soundCategory);
        return shot;
    }

}
