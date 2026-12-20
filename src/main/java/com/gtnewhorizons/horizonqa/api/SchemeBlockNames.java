package com.gtnewhorizons.horizonqa.api;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;

/// Lets a mod name the blocks of structure templates by its own scheme instead of block name and metadata, for blocks
/// whose metadata differs between installs.
///
/// A template block named with a registered prefix, such as `ml:Iron:block`, is resolved when the template loads and
/// takes no `meta`. The structure exporter writes the scheme's name for every block the scheme names.
/// Register schemes during init.
public final class SchemeBlockNames {

    /// A block registry name and metadata.
    public static final class BlockRef {

        public final String name;
        public final int meta;

        public BlockRef(String name, int meta) {
            this.name = name;
            this.meta = meta;
        }
    }

    /// Resolves a name carrying the scheme's prefix.
    public interface Resolver {

        /// The block `name` stands for, or null when it names none.
        BlockRef resolve(String name);
    }

    /// Names a block in the scheme.
    public interface Namer {

        /// The scheme's name for `block` at `meta`, prefix included, or null when the scheme does not name it.
        String name(Block block, int meta);
    }

    private static final Map<String, Resolver> RESOLVERS = new LinkedHashMap<>();
    private static final List<Namer> NAMERS = new ArrayList<>();

    private SchemeBlockNames() {}

    /// Registers a scheme whose names start with `prefix`, separator included (e.g. `ml:`).
    public static void register(String prefix, Resolver resolver, Namer namer) {
        if (RESOLVERS.putIfAbsent(prefix, resolver) != null) {
            throw new IllegalArgumentException("Block naming scheme already registered: " + prefix);
        }
        NAMERS.add(namer);
    }

    /// Whether `name` carries a registered prefix.
    public static boolean isSchemeName(String name) {
        return prefixOf(name) != null;
    }

    /// The block a prefixed `name` stands for, or null when no registered scheme resolves it.
    public static BlockRef resolve(String name) {
        String prefix = prefixOf(name);
        return prefix == null ? null
            : RESOLVERS.get(prefix)
                .resolve(name);
    }

    /// The first registered scheme's name for `block` at `meta`, or null when no scheme names it.
    public static String name(Block block, int meta) {
        for (Namer namer : NAMERS) {
            String name = namer.name(block, meta);
            if (name != null) return name;
        }
        return null;
    }

    private static String prefixOf(String name) {
        for (String prefix : RESOLVERS.keySet()) {
            if (name.startsWith(prefix)) return prefix;
        }
        return null;
    }
}
