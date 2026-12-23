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

import com.simsilica.es.EntityComponent;
import com.simsilica.es.EntityData;
import com.simsilica.es.EntityId;
import java.io.IOException;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.stream.Stream;
import toniarts.openkeeper.game.component.Position;

/**
 * A fingerprint of the state of a game: every component of every entity, the players and the flags of the level,
 * written out in a fixed order and hashed. Two runs that did the same have the same fingerprint, so it tells
 * whether a run can be repeated, and where two runs part: the state is hashed in parts, one for each component
 * type.
 */
final class StateHash {

    /** How deep the values of a component are followed */
    private static final int MAX_DEPTH = 8;
    private static final List<Class<? extends EntityComponent>> COMPONENT_TYPES = componentTypes();

    private StateHash() {
    }

    /** The entity component types of the game, by name: the classes of the package of {@link Position} */
    private static List<Class<? extends EntityComponent>> componentTypes() {
        String packageName = Position.class.getPackageName();
        try {
            Path classes = Path.of(Position.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            try (FileSystem jar = Files.isDirectory(classes) ? null : FileSystems.newFileSystem(classes);
                    Stream<Path> files = Files.list((jar != null ? jar.getPath("/") : classes).resolve(packageName.replace('.', '/')))) {
                List<Class<? extends EntityComponent>> types = new ArrayList<>();
                for (String file : files.map(f -> f.getFileName().toString()).sorted().toList()) {
                    if (file.endsWith(".class") && !file.contains("$")) {
                        Class<?> type = Class.forName(packageName + "." + file.substring(0, file.length() - ".class".length()));
                        if (EntityComponent.class.isAssignableFrom(type) && !type.isInterface() && !Modifier.isAbstract(type.getModifiers())) {
                            types.add(type.asSubclass(EntityComponent.class));
                        }
                    }
                }
                return types;
            }
        } catch (IOException | URISyntaxException | ClassNotFoundException e) {
            throw new IllegalStateException("the entity components can't be found", e);
        }
    }

    /**
     * The state of a game as text, in parts: {@code time}, {@code players}, {@code flags} and one part for each
     * component type that an entity has, by name. A part has a line for each entity, by id
     *
     * @param w the game
     * @return the parts, by name, in a fixed order
     */
    static Map<String, List<String>> state(WorldSource w) {
        Map<String, List<String>> parts = new LinkedHashMap<>();
        parts.put("time", List.of(String.valueOf(w.ticks())));
        // The whole game in every mode: the hash is the referee's
        // and of the fields it always had, so that a game keeps its hash: a keeper's defeat is in the entities anyway
        parts.put("players", LevelReadTools.players(w, Sight.all(w)).stream().map(p -> {
            Map<Object, Object> hashed = new LinkedHashMap<>((Map<?, ?>) p);
            hashed.remove("defeated");
            return text(hashed);
        }).toList());
        parts.put("flags", List.of(text(new TreeMap<>(w.flags()))));
        EntityData entityData = w.entityData();
        for (Class<? extends EntityComponent> type : COMPONENT_TYPES) {
            List<EntityId> entities = new ArrayList<>(entityData.findEntities(null, type));
            if (entities.isEmpty()) {
                continue;
            }
            entities.sort(Comparator.comparingLong(EntityId::getId));
            List<String> lines = new ArrayList<>(entities.size());
            for (EntityId entity : entities) {
                EntityComponent component = entityData.getComponent(entity, type);
                if (component != null) {
                    lines.add(entity.getId() + " " + text(component));
                }
            }
            parts.put(type.getSimpleName(), lines);
        }
        return parts;
    }

    /** The hash of each part of {@link #state}, by name */
    static Map<String, String> hashes(Map<String, List<String>> state) {
        Map<String, String> result = new LinkedHashMap<>();
        state.forEach((name, lines) -> result.put(name, hash(lines)));
        return result;
    }

    /** One hash of all parts */
    static String total(Map<String, String> hashes) {
        return hash(hashes.entrySet().stream().map(e -> e.getKey() + " " + e.getValue()).toList());
    }

    private static String hash(List<String> lines) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (String line : lines) {
                digest.update(line.getBytes(StandardCharsets.UTF_8));
                digest.update((byte) '\n');
            }
            return HexFormat.of().formatHex(digest.digest(), 0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A value as text that is the same whenever the value is: fields by name, sets and maps in order */
    static String text(Object value) {
        StringBuilder sb = new StringBuilder();
        write(value, sb, 0);
        return sb.toString();
    }

    private static void write(Object value, StringBuilder sb, int depth) {
        if (value == null || value instanceof CharSequence || value instanceof Number || value instanceof Boolean || value instanceof Character) {
            sb.append(value);
        } else if (value instanceof Enum<?> e) {
            sb.append(e.name());
        } else if (value instanceof EntityId id) {
            sb.append('#').append(id.getId());
        } else if (value instanceof Class<?> type) {
            sb.append(type.getName());
        } else if (depth >= MAX_DEPTH) {
            sb.append("...");
        } else if (value.getClass().isArray()) {
            sb.append('[');
            for (int i = 0; i < Array.getLength(value); i++) {
                write(Array.get(value, i), sb.append(i > 0 ? "," : ""), depth + 1);
            }
            sb.append(']');
        } else if (value instanceof Map<?, ?> map) {
            List<String> entries = new ArrayList<>();
            map.forEach((k, v) -> {
                StringBuilder entry = new StringBuilder();
                write(k, entry, depth + 1);
                write(v, entry.append('='), depth + 1);
                entries.add(entry.toString());
            });
            if (!(map instanceof SortedMap)) {
                entries.sort(null);
            }
            sb.append('{').append(String.join(",", entries)).append('}');
        } else if (value instanceof Collection<?> collection) {
            List<String> elements = new ArrayList<>();
            for (Object element : collection) {
                StringBuilder text = new StringBuilder();
                write(element, text, depth + 1);
                elements.add(text.toString());
            }
            if (collection instanceof Set && !(collection instanceof SortedSet)) {
                elements.sort(null);
            }
            sb.append('[').append(String.join(",", elements)).append(']');
        } else if (value.getClass().getName().startsWith("java.")) {
            sb.append(value);
        } else {
            sb.append(value.getClass().getSimpleName()).append('(');
            List<Field> fields = new ArrayList<>();
            for (Class<?> type = value.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
                for (Field field : type.getDeclaredFields()) {
                    if (!Modifier.isStatic(field.getModifiers()) && !Modifier.isTransient(field.getModifiers()) && !field.isSynthetic()) {
                        fields.add(field);
                    }
                }
            }
            fields.sort(Comparator.comparing(Field::getName));
            String separator = "";
            for (Field field : fields) {
                sb.append(separator).append(field.getName()).append('=');
                separator = ",";
                try {
                    field.setAccessible(true);
                    write(field.get(value), sb, depth + 1);
                } catch (ReflectiveOperationException | RuntimeException e) {
                    sb.append('?');
                }
            }
            sb.append(')');
        }
    }
}
