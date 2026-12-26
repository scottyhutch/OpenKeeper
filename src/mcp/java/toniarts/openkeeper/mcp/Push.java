/*
 * Copyright (C) 2014-2026 OpenKeeper
 *
 * OpenKeeper is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * OpenKeeper is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with OpenKeeper.  If not, see <http://www.gnu.org/licenses/>.
 */
package toniarts.openkeeper.mcp;

import com.simsilica.es.EntityId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import toniarts.openkeeper.game.component.CreatureAi;
import toniarts.openkeeper.game.component.CreatureComponent;
import toniarts.openkeeper.game.component.Health;
import toniarts.openkeeper.game.controller.KeeperActions;
import toniarts.openkeeper.game.controller.LevelWorld;
import toniarts.openkeeper.game.controller.creature.CreatureState;
import toniarts.openkeeper.game.controller.player.PlayerHandControl;
import toniarts.openkeeper.game.controller.room.IRoomController;
import toniarts.openkeeper.tools.convert.map.KeeperSpell;
import toniarts.openkeeper.utils.Point;

/**
 * A standing attack: what a player does by hand at the front, again and again, as one order. While time runs it picks
 * up the fighters that have gone back to their jobs and drops them on the keeper's foremost tile on the way to a
 * target, with some imps that claim on from there when no enemy is near, and it moves on as the land grows. It uses
 * the same hand, drops and spells as the player and nothing else, and it costs the same game time: a regather keeps the
 * hand busy for {@value #ACTION_SECONDS} game seconds, and a call that the player makes meanwhile waits for them (see
 * {@link #busySeconds()}). Once the keeper has Call to Arms the banner leads them on, a few steps at a time, over the
 * enemy's land too: towards the target, or while no open way there is seen, to the end of what is seen of it. It ends by itself when it is won, lost, or needed at home, with a {@code push_ended} event.
 */
final class Push {

    /** The game time that one regather, one lift of imps or one spell costs, as an order of the player does */
    static final double ACTION_SECONDS = 2;
    /** The least game seconds between two of them: a player looks before it clicks */
    static final double BETWEEN_SECONDS = 4;
    /** How far from the front a fighter still counts as there */
    static final int AT_FRONT = 4;
    /** Imps are only brought when no enemy is within this many tiles of the front */
    static final int IMP_PEACE = 6;
    /** How many imps shall work at the front when the player does not say */
    static final int DEFAULT_IMPS = 3;
    /** How many creatures that like to research stay at it when the player does not say: all of them left the army without its Warlocks */
    static final int DEFAULT_RESEARCHERS = 2;
    /** When the front has not moved for so many game seconds more imps go there: a room of the enemy takes them long to claim */
    private static final double STILL_SECONDS = 40;
    /** New imps are only made for the front while one costs no more than this ... */
    static final int IMP_PRICE = 10000;
    /** ... or no more than this part of the mana: each one makes the next dearer */
    static final int IMP_SHARE = 8;
    /** The least game seconds between two times that imps are brought or made: the last ones have to get to work first */
    static final double IMP_SECONDS = 20;
    /** New imps are only made for the front with this much mana left after it */
    static final int MANA_RESERVE = 10000;
    /** A banner that stands takes the last steps to the target with only this much mana left after it */
    static final int LAST_RESERVE = 1000;
    /** It ends when so little of the group that began is left that can fight, in percent */
    static final int BROKEN_PERCENT = 40;
    /** How many steps the Call to Arms banner goes on at a time towards an enemy that is seen ... */
    static final int BANNER_STEPS = 5;
    /** ... and where none is: every move costs the whole price of the spell */
    static final int BANNER_FAR = 10;
    /** The last steps to the target are always short ones: the group has to arrive there together */
    private static final int BANNER_NEAR = 24;
    /** With the banner up only fighters farther from it and from the front than this are carried */
    static final int FAR_BEHIND = 12;
    /** What the player leaves in the hand for so many game seconds the push puts down: with a full hand it can do nothing */
    static final double HAND_SECONDS = 10;
    /** Who the banner calls and who has not moved for so many game seconds is wedged in a crowd, and is carried */
    static final double WEDGED_SECONDS = 20;

    private final WorldSource w;
    private final Vigil vigil;
    private Point target;
    private int guard;
    private int researchers;
    private int imps;
    /** Whether an attack on the own Heart does not end it */
    private boolean keepGoing;
    private int most;
    private double began;
    private double acted;
    private double busyUntil;
    private int regathers;
    private int made;
    private int impMana;
    private double brought;
    private Point front;
    private double moved;
    private Point aim;
    /** Whether a Heart of an enemy stood at the target when the push began */
    private boolean heart;
    private int steps;
    private int firstSteps;
    /** Whether the push leads a Call to Arms banner, its own or one of the player that it has taken over. It takes it down when it ends */
    private boolean raised;
    /** Since when something is in the hand that the push has not lifted, negative for no time */
    private double held;
    /** How often it has put down what was left in the hand */
    private int putDown;
    private final Map<EntityId, Stand> stands = new HashMap<>();

    /** Where a fighter stands, and since when */
    private record Stand(Point tile, double since) {
    }

    /**
     * The foremost tile of the keeper
     *
     * @param tile the tile, fighters can be dropped on it
     * @param steps the steps from there to the target over open ground that the keeper sees, -1 when no open way is known
     * @param aim where the way leads that is open: the target, or without one the seen tile on it that is nearest to the target
     */
    record Front(Point tile, int steps, Point aim) {
    }

    Push(WorldSource w, Vigil vigil) {
        this.w = w;
        this.vigil = vigil;
    }

    boolean on() {
        return target != null;
    }

    /** For how many game seconds the hand is still busy with the last thing it did for the push */
    double busySeconds() {
        return on() ? Math.max(0, busyUntil - w.time()) : 0;
    }

    /**
     * The own tile that is nearest to a place, counted in steps over open ground the keeper sees. When no open way there is
     * seen, the tile nearest to where the seen way ends: a corridor of the enemy leads on, land beside it does not.
     * To be read inside {@link WorldSource#read}
     *
     * @param who a creature that is to be dropped there
     * @return {@code null} when the keeper has no land that takes the creature
     */
    Front front(Point to, EntityId who) {
        Steps ways = Steps.from(w, this::known, to, Steps.WALKER, Integer.MAX_VALUE);
        List<Point> land = LevelSummary.ownLand(w).stream().filter(p -> !w.map().isSolid(p)).sorted(Comparator
                .comparingInt((Point p) -> ways.reaches(p) ? ways.to(p) : Integer.MAX_VALUE / 2)
                .thenComparingInt(p -> square(p, to)).thenComparingInt(p -> p.y).thenComparingInt(p -> p.x)).toList();
        Point first = land.stream().filter(p -> KeeperActions.dropSpot(w, who, p).refusal() == null).findFirst().orElse(null);
        if (first == null || ways.reaches(first)) {
            return first == null ? null : new Front(first, ways.to(first), to);
        }
        Steps open = Steps.from(w, this::known, first, Steps.WALKER, Integer.MAX_VALUE);
        Point end = first;
        for (int y = 0; y < w.height(); y++) {
            for (int x = 0; x < w.width(); x++) {
                Point p = new Point(x, y);
                int nearer = open.reaches(p) ? Integer.compare(square(p, to), square(end, to)) : 1;
                if (nearer < 0 || nearer == 0 && open.to(p) < open.to(end)) {
                    end = p;
                }
            }
        }
        Steps back = Steps.from(w, this::known, end, Steps.WALKER, Integer.MAX_VALUE);
        Point nearest = land.stream().filter(p -> back.reaches(p) && KeeperActions.dropSpot(w, who, p).refusal() == null)
                .min(Comparator.comparingInt(back::to)).orElse(first);
        return new Front(nearest, -1, end);
    }

    /** Whether the way over a tile is known: in open mode as in level_dig_path, else what the keeper sees */
    private boolean known(Point p) {
        return !Sight.fog() || vigil.sees(p);
    }

    private static int square(Point a, Point b) {
        return (a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y);
    }

    /** Those that stay at the research, the ones that are at it now first */
    private List<EntityId> atBooks() {
        return w.creatures().stream().filter(id -> w.ownerOf(id) == LevelWorld.KEEPER && Vigil.active(w, id) && Vigil.fighter(w, id) && JobRooms.researcher(w, id))
                .sorted(Comparator.comparing((EntityId id) -> !LevelActionTools.researching(w, id)).thenComparingLong(EntityId::getId)).limit(researchers).toList();
    }

    /** The fighters of the keeper that can go, but for the guard: the ones nearest to the Heart stay */
    private List<EntityId> group() {
        List<EntityId> stay = atBooks();
        List<EntityId> fit = w.creatures().stream().filter(id -> w.ownerOf(id) == LevelWorld.KEEPER && w.tileOf(id) != null
                && Vigil.active(w, id) && Vigil.fighter(w, id) && healthy(id) && !stay.contains(id)).toList();
        EntityId heart = Attacks.heartOf(w, LevelWorld.KEEPER);
        Point home = heart == null ? null : w.tileOf(heart);
        if (home == null || guard == 0) {
            return fit;
        }
        return fit.stream().sorted(Comparator.comparingInt((EntityId id) -> -Vigil.distance(w.tileOf(id), home)).thenComparingLong(EntityId::getId))
                .limit(Math.max(0, fit.size() - guard)).toList();
    }

    private boolean healthy(EntityId id) {
        Health health = w.entityData().getComponent(id, Health.class);
        return health.health * 100L > (long) health.maxHealth * LevelActionTools.DEFAULT_MIN_HEALTH;
    }

    /** Whether the creature may be lifted now: not one that fights, flees or sleeps */
    private boolean free(EntityId id) {
        CreatureAi ai = w.entityData().getComponent(id, CreatureAi.class);
        CreatureState state = ai == null ? null : ai.getCreatureState();
        String doing = LevelSummary.doing(w, id);
        return state != CreatureState.SLEEPING && state != CreatureState.RECUPERATING && (doing.equals("idle") || doing.equals("working"));
    }

    /**
     * Begins the push, the first drop comes with the next tick
     *
     * @param keepGoing whether it goes on when the own Heart is attacked: in a race to the enemy Heart nobody can go home
     * @return why it can't, {@code null} if it has begun
     */
    String begin(Point to, int guard, int researchers, int imps, boolean keepGoing) {
        this.guard = guard;
        this.researchers = researchers;
        this.imps = imps;
        this.keepGoing = keepGoing;
        List<EntityId> group = group();
        if (group.isEmpty()) {
            return "no fighter can go: " + (guard > 0 ? "all that are fit stay as the guard of " + guard : "you have none that is fit and free");
        }
        Front at = front(to, group.get(0));
        if (at == null) {
            return "you have no land where a fighter can be dropped";
        }
        target = to;
        front = at.tile();
        aim = at.aim();
        heart = standingHeart();
        steps = firstSteps = at.steps();
        most = group.size();
        began = moved = w.time();
        acted = busyUntil = brought = Double.NEGATIVE_INFINITY;
        regathers = 0;
        made = 0;
        impMana = 0;
        held = -1;
        putDown = 0;
        stands.clear();
        vigil.gather(front, List.of());
        return null;
    }

    /** Ends the push without an event */
    void end() {
        target = null;
    }

    private void end(String why) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("tick", w.ticks());
        fields.put("tile", front == null ? null : List.of(front.x, front.y));
        fields.put("regathers", regathers);
        Point banner = !raised && KeeperActions.callToArms(w) instanceof KeeperActions.Banner up ? up.tile() : null;
        w.logEvent("push_ended", "The push to [" + target.x + ", " + target.y + "] has ended: " + why + (banner == null ? "" : ". The banner that you put up at ["
                + banner.x + ", " + banner.y + "] still holds your fighters there: level_cancel_call_to_arms calls them back"), fields);
        target = null;
    }

    /**
     * Does what is due now, at most one thing a tick. Called while time runs, outside of {@link WorldSource#read}: it
     * uses the hand as the tools do
     */
    void act() {
        if (!on()) {
            // A banner that still rises can't be taken down, so it is tried again
            if (raised && (w.cancelCallToArms() == null || w.read(() -> KeeperActions.callToArms(w) == null))) {
                raised = false;
            }
            return;
        }
        List<EntityId> lift = new ArrayList<>();
        Point[] at = {null};
        short[] spell = {0};
        EntityId[] left = {null};
        w.read(() -> {
            plan(lift, at, spell, left);
            return null;
        });
        if (left[0] != null) {
            if (LevelActionTools.dropNear(w, left[0], at[0]) == null) {
                putDown++;
            }
            acted = w.time();
            busyUntil = acted + ACTION_SECONDS;
            return;
        }
        if (spell[0] == KeeperActions.CALL_TO_ARMS_SPELL_ID) {
            if (w.callToArms(at[0].x, at[0].y) == null) {
                raised = true;
                busyUntil = w.time() + ACTION_SECONDS;
            }
            acted = w.time();
            return;
        }
        if (!on() || at[0] == null) {
            return;
        }
        if (spell[0] != 0) {
            int cost = w.read(() -> KeeperActions.castCost(w, spell[0]));
            if (w.castSpell(spell[0], null, at[0].x, at[0].y) == null) {
                made++;
                impMana += cost;
            }
        } else if (!carry(lift, at[0])) {
            return;
        }
        acted = w.time();
        busyUntil = acted + ACTION_SECONDS;
    }

    private void plan(List<EntityId> lift, Point[] at, short[] spell, EntityId[] left) {
        String over = over();
        if (over != null) {
            end(over);
            return;
        }
        if (w.time() - acted < BETWEEN_SECONDS) {
            return;
        }
        List<EntityId> group = group();
        if (group.size() * 100 < most * BROKEN_PERCENT) {
            end("only " + group.size() + " of the " + most + " fighters can still fight. Let them heal and train, and go again with more");
            return;
        }
        most = Math.max(most, group.size());
        Front now = front(target, group.get(0));
        if (now == null) {
            end("you have no land left to drop them on");
            return;
        }
        if (!now.tile().equals(front)) {
            moved = w.time();
        }
        front = now.tile();
        steps = now.steps();
        aim = now.aim();
        PlayerHandControl hand = w.game().getPlayerController(LevelWorld.KEEPER).getHandControl();
        if (hand.getCount() > 0) {
            // It is the player's to drop, but when it is forgotten there the whole push stands still
            held = held < 0 ? w.time() : held;
            if (w.time() - held >= HAND_SECONDS && w.entityData().getComponent(hand.peek(), CreatureComponent.class) != null) {
                at[0] = Vigil.fighter(w, hand.peek()) ? front : home(hand.peek());
                left[0] = at[0] == null ? null : hand.peek();
            }
            return;
        }
        held = -1;
        List<EntityId> away = group.stream().filter(id -> Vigil.distance(w.tileOf(id), front) > AT_FRONT && free(id)).toList();
        long there = group.stream().filter(id -> Vigil.distance(w.tileOf(id), front) <= AT_FRONT).count();
        KeeperActions.Banner banner = KeeperActions.callToArms(w);
        Point next = banner == null ? there * 2 >= group.size() ? ahead(front) : null : caughtUp(group, banner.tile()) ? ahead(banner.tile()) : null;
        if (next != null && (banner == null || !leavesEnemy(banner.tile(), next))) {
            at[0] = next;
            spell[0] = KeeperActions.CALL_TO_ARMS_SPELL_ID;
            return;
        }
        if (banner != null) {
            // They walk to the banner and stay there: only who is far behind or wedged is carried, since every drop stuns
            away = away.stream().filter(id -> Vigil.distance(w.tileOf(id), front) > FAR_BEHIND
                    && (banner.tile() == null || Vigil.distance(w.tileOf(id), banner.tile()) > FAR_BEHIND) || wedged(id, banner.tile())).toList();
            there = 0;
        }
        // In one group: a single one that lags behind comes with the next drop
        if (!away.isEmpty() && (banner == null && there * 2 < group.size() || away.size() >= 3)) {
            lift.addAll(away);
            away.forEach(stands::remove);
            at[0] = front;
            regathers++;
            return;
        }
        if (imps == 0 || w.time() - brought < IMP_SECONDS || enemyNear(front)) {
            return;
        }
        List<EntityId> workers = w.creatures().stream().filter(id -> w.ownerOf(id) == LevelWorld.KEEPER && w.tileOf(id) != null
                && Vigil.active(w, id) && !Vigil.fighter(w, id)).toList();
        int wanted = w.time() - moved > STILL_SECONDS ? imps * 2 : imps;
        long working = workers.stream().filter(id -> Vigil.distance(w.tileOf(id), front) <= AT_FRONT + 2).count();
        if (working >= wanted) {
            return;
        }
        KeeperSpell create = SpellWatch.own(w).stream().filter(s -> s.getName().equalsIgnoreCase("Create Imp")).findFirst().orElse(null);
        int mana = w.mana(LevelWorld.KEEPER);
        int cost = create == null ? 0 : KeeperActions.castCost(w, create.getKeeperSpellId());
        at[0] = front;
        brought = w.time();
        if (create != null && mana - cost >= MANA_RESERVE && cost <= Math.max(IMP_PRICE, mana / IMP_SHARE)) {
            spell[0] = create.getKeeperSpellId();
            return;
        }
        // When new ones are too dear some of the others come, the idle ones first, but no more than half of those that work
        List<EntityId> others = workers.stream().filter(id -> Vigil.distance(w.tileOf(id), front) > AT_FRONT + 2 && free(id)).toList();
        others.stream().filter(id -> LevelSummary.doing(w, id).equals("idle")).limit(wanted - working).forEach(lift::add);
        others.stream().filter(id -> !lift.contains(id)).limit(Math.min(wanted - working - lift.size(), Math.max(0, workers.size() / 2 - working - lift.size()))).forEach(lift::add);
        if (lift.isEmpty()) {
            at[0] = null;
        }
    }

    /** Whether the banner calls the fighter and it has long stood still away from it */
    private boolean wedged(EntityId id, Point banner) {
        Point tile = w.tileOf(id);
        Stand stand = stands.get(id);
        if (stand == null || Vigil.distance(stand.tile(), tile) > 1) {
            stands.put(id, new Stand(tile, w.time()));
            return false;
        }
        return banner != null && Vigil.distance(tile, banner) > IMP_PEACE && w.time() - stand.since() >= WEDGED_SECONDS;
    }

    /** The own tile beside the Heart that takes the creature, its middle is left out: it swallows an imp */
    private Point home(EntityId id) {
        EntityId object = Attacks.heartOf(w, LevelWorld.KEEPER);
        Point heart = object == null ? null : w.tileOf(object);
        return heart == null ? null : LevelSummary.ownLand(w).stream().filter(p -> !w.map().isSolid(p) && Vigil.distance(p, heart) > 2 && KeeperActions.dropSpot(w, id, p).refusal() == null)
                .min(Comparator.comparingInt((Point p) -> Vigil.distance(p, heart)).thenComparingInt(p -> p.y).thenComparingInt(p -> p.x)).orElse(null);
    }

    /** Whether the banner has done its work where it stands: most of the group are there and no enemy fighter is in sight of it */
    private boolean caughtUp(List<EntityId> group, Point banner) {
        return banner != null && group.stream().filter(id -> Vigil.distance(w.tileOf(id), banner) <= IMP_PEACE).count() * 10 >= group.size() * 6;
    }

    /**
     * Whether an enemy that is fought round the banner would be out of the reach of a fight with the banner at the next
     * place. One in the next room, with a wall between, is not fought here, however near it is
     */
    private boolean leavesEnemy(Point banner, Point next) {
        float reach = LevelReadTools.fightDistance(w);
        // Twice the reach is the way to the farthest corner of it over open floor
        Steps ways = Steps.from(w, this::known, banner, Steps.FLIER, (int) (2 * reach));
        return enemies().anyMatch(p -> Vigil.distance(p, banner) <= reach && Vigil.distance(p, next) > reach && ways.reaches(p));
    }

    /** Whether an enemy fighter is in sight of a place */
    private boolean enemyNear(Point place) {
        return enemies().anyMatch(p -> Vigil.distance(p, place) <= IMP_PEACE);
    }

    /** Where the enemy fighters stand that are in sight */
    private Stream<Point> enemies() {
        return w.creatures().stream().filter(id -> Vigil.enemy(w.ownerOf(id)) && w.tileOf(id) != null && known(w.tileOf(id))
                && Vigil.active(w, id) && Vigil.fighter(w, id)).map(w::tileOf);
    }

    /**
     * Where the Call to Arms banner goes next: some steps on along the open way to the target, or as far as it is seen
     *
     * @return {@code null} without the spell or the mana, or when it is there
     */
    private Point ahead(Point from) {
        KeeperSpell call = SpellWatch.own(w).stream().filter(s -> s.getKeeperSpellId() == KeeperActions.CALL_TO_ARMS_SPELL_ID).findFirst().orElse(null);
        int left = w.mana(LevelWorld.KEEPER) - KeeperActions.callToArmsCost(w);
        if (from == null || call == null || left < LAST_RESERVE) {
            return null;
        }
        Steps ways = Steps.from(w, this::known, aim, Steps.WALKER, Integer.MAX_VALUE);
        int last = aim.equals(target) ? 1 : 0;
        int unseen = Vigil.distance(aim, target);
        if (!ways.reaches(from) || left < MANA_RESERVE && (last == 0 || KeeperActions.callToArms(w) == null || ways.to(from) > BANNER_STEPS)) {
            return null;
        }
        Point best = null;
        Point p = from;
        for (int i = 0; i < BANNER_FAR && ways.to(p) > last && (i < BANNER_STEPS || ways.to(p) + unseen > BANNER_NEAR && !enemyNear(p)); i++) {
            Point q = p;
            p = List.of(new Point(q.x + 1, q.y), new Point(q.x - 1, q.y), new Point(q.x, q.y + 1), new Point(q.x, q.y - 1)).stream()
                    .filter(n -> n.x >= 0 && n.y >= 0 && n.x < w.width() && n.y < w.height() && ways.to(n) == ways.to(q) - 1).findFirst().orElseThrow();
            if (KeeperActions.callToArmsRefusal(w, p) == null) {
                best = p;
            }
        }
        return best;
    }

    private boolean standingHeart() {
        IRoomController room = w.map().getRoomControllerByCoordinates(target);
        return room != null && room.isDungeonHeart() && !room.isDestroyed();
    }

    /** Why the push is over, {@code null} if it goes on */
    private String over() {
        if (w.won() != null) {
            return "the level is over";
        }
        if (heart && !standingHeart()) {
            return "the Dungeon Heart there has fallen. Its land is nobody's now and can be claimed. Heal and feed the fighters, and push on the next Heart";
        }
        if (keepGoing) {
            return null;
        }
        List<EntityId> attackers = vigil.current().stream().filter(t -> t.what() == Vigil.What.HEART).flatMap(t -> t.attackers().stream())
                .distinct().filter(id -> w.entityData().getComponent(id, Health.class) != null).toList();
        Approach home = vigil.approach();
        return attackers.isEmpty() || LevelAdviceTools.verdict(home.strength(home.fightersAtHome()), home.strength(attackers), true).equals("stronger")
                ? null : "your Dungeon Heart is attacked and those at home are not enough. Gather the fighters there (level_gather_fighters), "
                + "or give the push again with keepGoing=true if their Heart falls first";
    }

    /** Lifts them as the hand can hold and drops them on the tile; {@code false} if none could be lifted */
    private boolean carry(List<EntityId> ids, Point to) {
        List<EntityId> left = new ArrayList<>(ids);
        boolean any = false;
        while (!left.isEmpty()) {
            List<EntityId> picked = new ArrayList<>();
            while (!left.isEmpty() && !w.read(() -> w.game().getPlayerController(LevelWorld.KEEPER).getHandControl().isFull())) {
                EntityId id = left.remove(0);
                if (w.pickUp(id) == null) {
                    picked.add(id);
                }
            }
            if (picked.isEmpty()) {
                break;
            }
            any = true;
            for (int i = picked.size() - 1; i >= 0; i--) {
                if (LevelActionTools.dropNear(w, picked.get(i), to) != null) {
                    return true;
                }
            }
        }
        return any;
    }

    /** How many fighters are in the group now */
    int size() {
        return group().size();
    }

    /** What the answers tell of the push. To be read inside {@link WorldSource#read} */
    Map<String, Object> describe() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("target", List.of(target.x, target.y));
        result.put("front", List.of(front.x, front.y));
        result.put("stepsToTarget", steps < 0 ? "no open way seen" : steps);
        if (firstSteps >= 0 && steps >= 0 && firstSteps != steps) {
            result.put("stepsAtTheStart", firstSteps);
        }
        Point banner = KeeperActions.callToArms(w) instanceof KeeperActions.Banner up ? up.tile() : null;
        if (steps < 0 && Vigil.distance(aim, banner == null ? front : banner) > 1) {
            result.put("leadsTo", List.of(aim.x, aim.y));
        } else if (steps < 0) {
            result.put("way", LevelPathTools.tags(w, vigil, target));
        }
        List<EntityId> group = group();
        result.put("fighters", group.size());
        if (most > group.size()) {
            result.put("began", most);
        }
        if (keepGoing) {
            result.put("keepGoing", true);
        }
        result.put("stay", Map.of("guard", guard, "researchers", atBooks().size()));
        if (banner == null) {
            result.put("atFront", group.stream().filter(id -> Vigil.distance(w.tileOf(id), front) <= AT_FRONT).count());
        }
        result.put("regathers", regathers);
        if (held >= 0) {
            result.put("waits", "your hand is not empty, so nobody is carried: drop what it holds (level_drop_all), or it is put down in a moment");
        }
        if (putDown > 0) {
            result.put("putDown", putDown);
        }
        if (made > 0) {
            result.put("impsMade", made);
            result.put("impMana", impMana);
        }
        if (banner != null) {
            Steps ways = Steps.from(w, this::known, target, Steps.WALKER, Integer.MAX_VALUE);
            result.put("banner", List.of(banner.x, banner.y));
            // Who is near the front can still queue before a hole in a wall: only at the banner they fight
            List<Point> behind = group.stream().map(w::tileOf).filter(p -> Vigil.distance(p, banner) > IMP_PEACE).toList();
            result.put("atBanner", group.size() - behind.size());
            if (!behind.isEmpty()) {
                Point last = behind.stream().max(Comparator.comparingInt((Point p) -> ways.reaches(p) ? ways.to(p) : Integer.MAX_VALUE)).orElseThrow();
                result.put("onTheWay", Map.of("n", behind.size(), "last", List.of(last.x, last.y)));
            }
            if (ways.reaches(banner)) {
                result.put("stepsFromBanner", ways.to(banner));
            }
        }
        result.put("seconds", Math.round(w.time() - began));
        return result;
    }
}
