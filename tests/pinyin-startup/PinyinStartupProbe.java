package io.github.wickidcow.jegtest;

import io.github.thebusybiscuit.slimefun4.api.SlimefunAddon;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun4.core.guide.SlimefunGuide;
import io.github.thebusybiscuit.slimefun4.core.guide.SlimefunGuideImplementation;
import io.github.thebusybiscuit.slimefun4.core.guide.SlimefunGuideMode;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun4.core.multiblocks.MultiBlockMachine;
import java.net.JarURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.Collection;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.concurrent.atomic.AtomicInteger;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

/** Real-server fixture; only core, JEG and this probe are installed in its fresh world. */
public final class PinyinStartupProbe extends JavaPlugin implements SlimefunAddon, Listener {
    private static final String SEARCH = "com.balugaq.jeg.api.groups.SearchGroup";
    private static final String STYLE = "com.github.houbb.pinyin.constant.enums.PinyinStyleEnum";
    private static final String SEARCH_LOADER = "com.balugaq.jeg.api.SearchGroupLoader";
    private static final String OUTPUT_NAME = "jeg native search provider output";
    private static final String RUNTIME_EXTRA = "jeg runtime extra search name";
    private SlimefunItem chineseItem;
    private SlimefunItem providerMachine;
    private final AtomicInteger providerCalls = new AtomicInteger();
    private final AtomicInteger invalidProviderCalls = new AtomicInteger();
    private String phase;
    private boolean started;
    private int fixtureJoinEvents;
    private boolean fixtureFirstJoin;
    private boolean candidateVerified;
    private final PinyinStartupProbeShutdownWitness shutdownWitness = new PinyinStartupProbeShutdownWitness(Path.of("."));
    private java.lang.reflect.Method shutdownSnapshot;

    @Override
    public void onEnable() {
        require("disposable-only".equals(System.getProperty("jeg.pinyin.probe")), "Missing fixture authorization");
        Bukkit.getPluginManager().registerEvents(this, this);
        Plugin jeg = Bukkit.getPluginManager().getPlugin("JustEnoughGuide");
        if (jeg != null && jeg.isEnabled()) {
            // This item exists only in the disposable test plugin, so actual
            // initialized search caches can prove opt-in transliteration.
            ItemGroup group = new ItemGroup(new NamespacedKey(this, "pinyin_fixture"), new ItemStack(Material.BOOK));
            ItemStack[] recipe = new ItemStack[9];
            recipe[0] = new ItemStack(Material.PAPER);
            chineseItem = new SlimefunItem(group,
                    new SlimefunItemStack("JEG_PINYIN_FIXTURE", Material.PAPER, "中国"),
                    RecipeType.ENHANCED_CRAFTING_TABLE, recipe);
            chineseItem.register(this);

            ItemStack[] structure = new ItemStack[9];
            structure[4] = new ItemStack(Material.IRON_BLOCK);
            ItemStack output = new ItemStack(Material.PAPER);
            var meta = output.getItemMeta();
            meta.setDisplayName(OUTPUT_NAME);
            output.setItemMeta(meta);
            providerMachine = new MultiBlockMachine(group,
                    new SlimefunItemStack("JEG_NATIVE_SEARCH_PROVIDER", Material.IRON_BLOCK, "JEG Native Provider"),
                    structure, new ItemStack[] {new ItemStack(Material.STICK), output}, BlockFace.SELF) {
                @Override
                public List<ItemStack> getDisplayRecipes() {
                    boolean searchProviderCall = StackWalker.getInstance().walk(frames -> frames
                            .anyMatch(frame -> frame.getClassName().startsWith(SEARCH_LOADER)));
                    if (searchProviderCall) {
                        int calls = providerCalls.incrementAndGet();
                        boolean owner = Bukkit.isPrimaryThread() && PinyinStartupProbe.this.isEnabled();
                        if (!owner) invalidProviderCalls.incrementAndGet();
                        if (shutdownWitness.isArmed()) {
                            try {
                                require(owner, "Shutdown scan entered off its provider owner");
                                getLogger().info("JEG_SEARCH_SHUTDOWN_ENTERED phase=" + phase);
                                shutdownWitness.enter(shutdownSnapshot.invoke(null), calls, owner, 5000);
                                List<ItemStack> recipes = super.getDisplayRecipes();
                                shutdownWitness.returned(shutdownSnapshot.invoke(null), providerCalls.get(), owner);
                                getLogger().info("JEG_SEARCH_SHUTDOWN_RETURNED phase=" + phase);
                                return recipes;
                            } catch (Exception failure) {
                                if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
                                fail(failure);
                                throw new IllegalStateException("Disposable pending shutdown scan failed", failure);
                            }
                        }
                    }
                    return super.getDisplayRecipes();
                }

                @Override
                public void onInteract(Player player, Block block) {
                    // The disposable fixture is never a placed machine.
                }
            };
            providerMachine.register(this);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onFixtureJoin(PlayerJoinEvent event) {
        if (event.getPlayer().getName().equals("JEGPinyinBot")) {
            fixtureJoinEvents++;
            fixtureFirstJoin = !event.getPlayer().hasPlayedBefore();
        }
    }

    @Override
    public void onDisable() {
        try {
            require(started && phase != null && Bukkit.getServer().isStopping(), "Probe did not finish during normal server shutdown");
            String details = "";
            if (!phase.equals("control")) {
                require(candidateVerified && shutdownSnapshot != null, "Missing verified candidate shutdown scan");
                Plugin jeg = Bukkit.getPluginManager().getPlugin("JustEnoughGuide");
                require(jeg != null && jeg.isEnabled(), "Fixture must witness pending scan before JEG disable");
                details = shutdownWitness.verify(shutdownSnapshot.invoke(null), providerCalls.get(),
                    Bukkit.isPrimaryThread(), Bukkit.getServer().isStopping(), invalidProviderCalls.get());
                getLogger().info("JEG_SEARCH_SHUTDOWN_PENDING PASS phase=" + phase);
            }
            Files.writeString(Path.of("probe-shutdown.txt"), "status=PASS\nphase=" + phase + "\nserver_stopping=true\n" + details);
        } catch (Exception failure) {
            getLogger().log(Level.SEVERE, "JEG_PINYIN_PROBE_FAIL during shutdown", failure);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] arguments) {
        try {
            require(sender instanceof ConsoleCommandSender, "Console-only execution");
            require(arguments.length == 1, "Exactly one phase is required");
            if (arguments[0].equals("shutdown-scan")) {
                require(started && candidateVerified && !phase.equals("control") && !shutdownWitness.isArmed(),
                    "Shutdown scan requires a completed candidate probe");
                Plugin jeg = Bukkit.getPluginManager().getPlugin("JustEnoughGuide");
                require(jeg != null && jeg.isEnabled() && Bukkit.isPrimaryThread() && !Bukkit.getServer().isStopping(),
                    "Shutdown scan must start on the live server owner");
                Class<?> loader = Class.forName(SEARCH_LOADER, true, jeg.getClass().getClassLoader());
                shutdownSnapshot = loader.getMethod("snapshot");
                checkReloadBeforeStop(loader);
                return true;
            }
            require(!started, "Single normal probe execution");
            phase = arguments[0];
            require(Set.of("control", "candidate-off", "candidate-on").contains(phase), "Unknown phase");
            require(Files.readString(Path.of("probe-phase.txt")).trim().equals(phase), "Phase authorization mismatch");
            require(Bukkit.isPrimaryThread() && "127.0.0.1".equals(Bukkit.getIp()) && !Bukkit.getOnlineMode(),
                    "Disposable loopback offline server required");
            require("jeg-pinyin-fixture".equals(Bukkit.getWorlds().getFirst().getName()), "Wrong fixture world");
            require(Bukkit.getMinecraftVersion().equals(System.getProperty("jeg.pinyin.minecraft")), "Wrong native Minecraft version");
            require(Files.readString(Path.of("acquisition-blocker-armed.txt")).trim().equals("ARMED"), "Blocker was not armed");
            require("4.1.75".equals(Slimefun.getVersion()) && Slimefun.instance().isEnabled(), "Wrong published core");
            require(Bukkit.getPluginManager().getPlugins().length == 3, "A peer plugin could mask missing dependencies");
            Plugin jeg = Bukkit.getPluginManager().getPlugin("JustEnoughGuide");
            require(jeg != null, "JEG was not discovered");
            started = true;
            if (phase.equals("control")) {
                require(Bukkit.getOnlinePlayers().isEmpty(), "Control must not have online players");
                require("2.1.72".equals(jeg.getPluginMeta().getVersion()) && !jeg.isEnabled(),
                        "Published negative control did not reproduce JEG startup failure");
                require(Files.readAllLines(Path.of("acquisition-attempts.txt")).stream()
                        .anyMatch(url -> url.contains("/com/github/houbb/pinyin/0.4.0/")),
                        "Control failed without reaching the real Pinyin acquisition path");
                result("CONTROL_REPRODUCED", "jeg_enabled=false\n");
                return true;
            }
            require(jeg.isEnabled() && jeg.getPluginMeta().getVersion().equals(System.getProperty("jeg.pinyin.candidate")),
                    "Candidate JEG is not enabled at the expected version");
            require(chineseItem != null && SlimefunItem.getById("JEG_PINYIN_FIXTURE") == chineseItem,
                    "Native search fixture item is not registered");
            require(providerMachine != null && SlimefunItem.getById("JEG_NATIVE_SEARCH_PROVIDER") == providerMachine,
                    "Native search provider is not registered");
            Class<?> search = Class.forName(SEARCH, true, jeg.getClass().getClassLoader());
            search.getMethod("load").invoke(null);
            SlimefunItem motor = SlimefunItem.getById("ELECTRIC_MOTOR");
            require(motor != null, "Expected real core item is missing");
            Class<?> indexLoader = Class.forName(SEARCH_LOADER, true, jeg.getClass().getClassLoader());
            var snapshot = indexLoader.getMethod("snapshot");
            var rebuild = indexLoader.getMethod("load");
            var directDisplayMatch = indexLoader.getMethod("matchesCurrentDisplayName", String.class, String.class);
            new BukkitRunnable() {
                private int polls;
                private Object firstGeneration;
                private int initialProviderCalls;
                @Override
                public void run() {
                    try {
                        Collection<?> available = (Collection<?>) search.getField("AVAILABLE_ITEMS").get(null);
                        Map<?, ?> cache = (Map<?, ?>) search.getField("KEYWORD_CACHE").get(null);
                        Object entries = cache.get('m');
                        Map<?, ?> names = (Map<?, ?>) search.getField("DISPLAY_ITEM_NAMES_CACHE").get(null);
                        Object outputNames = names.get(providerMachine.getId());
                        boolean ready = available.contains(motor) && available.contains(chineseItem)
                                && available.contains(providerMachine)
                                && entries instanceof Collection<?> matching && matching.contains(motor)
                                && outputNames instanceof Collection<?> outputs && outputs.contains(OUTPUT_NAME);
                        Object current = snapshot.invoke(null);
                        require(invalidProviderCalls.get() == 0, "Search called a live recipe provider off-owner or after disable");
                        if (ready && firstGeneration == null) {
                            require(providerCalls.get() > 0, "Search never invoked the native recipe provider");
                            firstGeneration = current;
                            initialProviderCalls = providerCalls.get();
                            addRuntimeSearchName(search);
                            rebuild.invoke(null);
                            rebuild.invoke(null);
                            require(snapshot.invoke(null) == firstGeneration,
                                    "A pending rebuild replaced the complete published generation");
                            verifyCacheCommands(indexLoader, search, current);
                        } else if (ready && firstGeneration != null && current != firstGeneration) {
                            require(providerCalls.get() > initialProviderCalls, "New generation never called the provider");
                            require(!indexEntries(current, "keywords").isEmpty() && !indexEntries(current, "displayRecipes").isEmpty(),
                                    "Rebuild did not restore both cleared search sections");
                            require(Boolean.TRUE.equals(directDisplayMatch.invoke(null, providerMachine.getId(), OUTPUT_NAME)),
                                    "Native output disappeared after rebuild");
                            require(Boolean.TRUE.equals(directDisplayMatch.invoke(null, providerMachine.getId(), RUNTIME_EXTRA)),
                                    "Runtime search contribution disappeared after rebuild");
                            cancel();
                            getLogger().info("JEG_SEARCH_INDEX_OWNER PASS phase=" + phase);
                            verifyCandidate(jeg, search, motor);
                            return;
                        }
                        require(++polls <= 140, "Actual JEG search generations never became ready"
                                + " firstGeneration=" + (firstGeneration != null) + " available=" + available.size()
                                + " keywordKeys=" + cache.size() + " outputNameKeys=" + names.size()
                                + " providerCalls=" + providerCalls.get() + " initialProviderCalls=" + initialProviderCalls
                                + " ready=" + ready);
                    } catch (Throwable failure) {
                        cancel();
                        fail(failure);
                    }
                }
            }.runTaskTimer(this, 10L, 10L);
        } catch (Throwable failure) {
            fail(failure);
        }
        return true;
    }

    private static Map<String, SlimefunItem> searchableItems(Object index) throws ReflectiveOperationException {
        Map<String, SlimefunItem> result = new HashMap<>();
        for (Object entry : (Collection<?>) index.getClass().getMethod("available").invoke(index)) {
            SlimefunItem item = (SlimefunItem) entry;
            require(result.put(item.getId(), item) == null, "Duplicate searchable ID " + item.getId());
        }
        return result;
    }

    // Run after player acceptance, before the independent pending-stop handshake.
    private void checkReloadBeforeStop(Class<?> loader) throws Exception {
        Object original = shutdownSnapshot.invoke(null);
        var items = searchableItems(original);
        var proxies = items.values().stream().filter(item -> item.getId().contains("JEG_VANILLA_")).toList();
        require(!proxies.isEmpty(), "Missing vanilla guide entries before reload");
        // Paper may queue nested console commands until this probe command returns.
        // Dispatch from a scheduler tick and observe retirement before checking the rebuild.
        new BukkitRunnable() {
            private int polls;
            private Object reset;

            @Override
            public void run() {
                try {
                    if (polls++ == 0) {
                        require(Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "jeg reload"),
                                "JEG reload command missing");
                    }
                    Object next = shutdownSnapshot.invoke(null);
                    if (reset == null) {
                        require(polls <= 20, "Reload did not retire the old search index");
                        if (next == original) return;
                        require(searchableItems(next).isEmpty(), "Reload skipped search index retirement");
                        reset = next;
                        return;
                    }
                    require(polls <= 1200, "Reload did not finish rebuilding search");
                    if (next == reset) return;
                    require(next != original, "Reload republished the stale search index");
                    cancel();
                    var rebuilt = searchableItems(next);
                    require(rebuilt.keySet().equals(items.keySet()), "Reload changed searchable IDs");
                    for (var proxy : proxies) {
                        require(rebuilt.get(proxy.getId()) == proxy && SlimefunItem.getById(proxy.getId()) == proxy,
                                "Reload lost or replaced a vanilla guide entry " + proxy.getId());
                    }
                    getLogger().info("JEG_SEARCH_RELOAD PASS phase=" + phase + " vanilla=" + proxies.size());
                    shutdownWitness.arm(next, providerCalls.get(), Bukkit.isPrimaryThread());
                    loader.getMethod("load").invoke(null);
                } catch (Throwable failure) {
                    cancel();
                    fail(failure);
                }
            }
        }.runTaskTimer(this, 1L, 1L);
    }

    private static Map<?, ?> indexEntries(Object snapshot, String section) throws ReflectiveOperationException {
        return (Map<?, ?>) snapshot.getClass().getMethod(section).invoke(snapshot);
    }

    private static void verifyCacheCommands(Class<?> loader, Class<?> search, Object original) throws Exception {
        var snapshot = loader.getMethod("snapshot");
        Map<?, ?> keywords = indexEntries(original, "keywords");
        Map<?, ?> outputs = indexEntries(original, "displayRecipes");
        require(!keywords.isEmpty() && !outputs.isEmpty(), "Cannot test clear on an empty index");
        var keywordMirror = (Map<?, ?>) search.getField("KEYWORD_CACHE").get(null);
        var outputMirror = (Map<?, ?>) search.getField("DISPLAY_RECIPES_CACHE").get(null);
        var keywordApi = (Map<?, ?>) loader.getMethod("getKeywordCacheMap").invoke(null);
        var outputApi = (Map<?, ?>) loader.getMethod("getDisplayRecipesCacheMap").invoke(null);
        require(Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "jeg cache kw clear"), "Keyword command failed");
        Object one = snapshot.invoke(null);
        require(indexEntries(one, "keywords").isEmpty() && keywordMirror.isEmpty() && keywordApi.isEmpty(),
                "Keyword clear missed a reader");
        require(indexEntries(one, "displayRecipes") == outputs && !outputMirror.isEmpty() && !outputApi.isEmpty(),
                "Keyword clear disturbed display recipes");
        require(Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "jeg cache dr clear"), "Recipe command failed");
        Object both = snapshot.invoke(null);
        require(indexEntries(both, "displayRecipes").isEmpty() && outputMirror.isEmpty() && outputApi.isEmpty()
                        && indexEntries(both, "keywords").isEmpty(), "Recipe clear missed a reader");
        require(!keywords.isEmpty() && !outputs.isEmpty(), "A clear mutated a captured snapshot");
    }

    @SuppressWarnings("unchecked")
    private void addRuntimeSearchName(Class<?> search) throws Exception {
        Map<String, Set<String>> special = (Map<String, Set<String>>) search.getField("SPECIAL_CACHE").get(null);
        special.computeIfAbsent(providerMachine.getId(), id -> new java.util.HashSet<>()).add(RUNTIME_EXTRA);
    }

    private void verifyCandidate(Plugin jeg, Class<?> search, SlimefunItem motor) throws Exception {
        boolean connectedLane = !Bukkit.getMinecraftVersion().equals("26.3");
        Player player = Bukkit.getPlayerExact("JEGPinyinBot");
        int firstJoinGuideCount = -1;
        if (connectedLane) {
            require(player != null && player.isOnline() && Bukkit.getOnlinePlayers().size() == 1, "Real connected fixture player required");
            require(fixtureJoinEvents == 1 && fixtureFirstJoin, "Exactly one real first-join event is required");
            require(Slimefun.getCfg().getBoolean("guide.receive-on-first-join")
                    && Slimefun.getWorldSettingsService().isWorldEnabled(player.getWorld()),
                    "The fresh fixture player must be eligible for core guide delivery");
            // Check before any guide command or search operation can give this player an item.
            firstJoinGuideCount = countGuides(player);
            require(firstJoinGuideCount == 1, "Expected exactly one first-join guide, found " + firstJoinGuideCount);
            getLogger().info("JEG_FIRST_JOIN_GUIDE player=JEGPinyinBot phase=" + phase
                    + " count=1 events=1 new_player=true");
        } else {
            require(Bukkit.getOnlinePlayers().isEmpty(), "Milestone cache/API lane must not claim a connected player");
            require(fixtureJoinEvents == 0, "Milestone cache/API lane must not claim a native join event");
        }
        boolean pinyin = phase.equals("candidate-on");
        ClassLoader loader = jeg.getClass().getClassLoader();
        URL source = jeg.getClass().getProtectionDomain().getCodeSource().getLocation();
        for (String name : List.of("com.github.houbb.pinyin.util.PinyinHelper", STYLE,
                "com.github.houbb.opencc4j.support.data.impl.OpenccDatas",
                "com.github.houbb.heaven.util.io.StreamUtil", "com.github.houbb.nlp.common.constant.NlpConst")) {
            Class<?> type = Class.forName(name, true, loader);
            require(type.getClassLoader() == loader && source.equals(type.getProtectionDomain().getCodeSource().getLocation()),
                    "Dependency came from outside the candidate JAR: " + name);
        }
        int dictionaries = 0;
        for (String line : Files.readAllLines(Path.of("dictionaries.sha256"))) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] row = line.split("  ", 2);
            require(row.length == 2, "Malformed dictionary evidence");
            URL resource = loader.getResource(row[1]);
            require(resource != null && resource.openConnection() instanceof JarURLConnection connection
                    && source.equals(connection.getJarFileURL()), "Dictionary came from outside the candidate: " + row[1]);
            try (var input = resource.openStream()) {
                require(row[0].equals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(input.readAllBytes()))),
                        "Dictionary bytes changed: " + row[1]);
            }
            dictionaries++;
        }
        require(dictionaries == 20, "Incomplete dictionary evidence");
        Object manager = jeg.getClass().getMethod("getConfigManager").invoke(null);
        require(Boolean.valueOf(pinyin).equals(manager.getClass().getMethod("isPinyinSearch").invoke(manager)), "Wrong Pinyin configuration");
        List<?> shared = (List<?>) manager.getClass().getMethod("getSharedChars").invoke(manager);
        require(shared.size() > 100 && shared.stream().anyMatch(pair -> pair.toString().contains("国") && pair.toString().contains("國")),
                "OpenCC shared-character dictionaries failed to initialize");
        Class<?> style = loader.loadClass(STYLE);
        Object firstLetter = style.getField("FIRST_LETTER").get(null);
        var transliterate = search.getMethod("getPinyin", String.class, style);
        require("zg".equals(transliterate.invoke(null, "中国", firstLetter)), "Public simplified Pinyin API failed");
        require("zg".equals(transliterate.invoke(null, "中國", firstLetter)), "Public traditional Pinyin API failed");

        for (SlimefunGuideMode mode : SlimefunGuideMode.values()) {
            SlimefunGuideImplementation guide = Slimefun.getRegistry().getSlimefunGuide(mode);
            String expected = "com.balugaq.jeg.implementation.guide."
                    + (mode == SlimefunGuideMode.SURVIVAL_MODE ? "SurvivalGuideImplementation" : "CheatGuideImplementation");
            require(guide.getClass().getName().equals(expected) && guide.getClass().getClassLoader() == loader,
                    "JEG does not own the actual " + mode + " guide");
            String ordinary = ChatColor.stripColor(motor.getItemName()).toLowerCase(Locale.ROOT);
            if (connectedLane) {
                require(results(search, guide, player, ordinary, pinyin).contains(motor), "Actual ordinary guide search lost the core item");
                require(results(search, guide, player, "中国", pinyin).contains(chineseItem), "Actual Chinese-name search failed");
                require(results(search, guide, player, "zg", pinyin).contains(chineseItem) == pinyin,
                        "Actual Pinyin search did not respect opt-in configuration");
                require(results(search, guide, player, "%" + OUTPUT_NAME, pinyin).contains(providerMachine),
                        "Native display-name search lost the provider");
                require(results(search, guide, player, "%" + RUNTIME_EXTRA, pinyin).contains(providerMachine),
                        "Native display-name search lost the runtime contribution");
            } else {
                // No pinned protocol-777 client is available. This lane proves
                // the actual native cache and API, without claiming GUI/player coverage.
                var match = search.getMethod("isSearchFilterApplicable", String.class, String.class, boolean.class);
                require(Boolean.TRUE.equals(match.invoke(null, ordinary, ordinary, false)), "Native ordinary search API failed");
                require(Boolean.valueOf(pinyin).equals(match.invoke(null, "中国", "zg", pinyin)), "Native Pinyin search API ignored configuration");
                Map<?, ?> cache = (Map<?, ?>) search.getField("KEYWORD_CACHE").get(null);
                for (char letter : ordinary.toCharArray()) {
                    require(cache.get(letter) instanceof Collection<?> matching && matching.contains(motor), "Native ordinary item cache is incomplete");
                }
                require(cache.get('国') instanceof Collection<?> chinese && chinese.contains(chineseItem), "Native Chinese cache is incomplete");
                for (char letter : new char[] {'z', 'g'}) {
                    boolean present = cache.get(letter) instanceof Collection<?> matching && matching.contains(chineseItem);
                    require(present == pinyin, "Native Pinyin cache ignored configuration");
                }
            }
        }
        require(Files.size(Path.of("acquisition-attempts.txt")) == 0, "Candidate still attempted optional library acquisition");
        candidateVerified = true;
        result("PASS", "jeg_enabled=true\npinyin=" + pinyin
                + "\nguides_owned=2\nordinary_search=true\npinyin_search_respects_config=true\n"
                + "search_provider_owner=true\nsearch_rebuild_generation=true\nsearch_runtime_extra=true\nsearch_cache_controls=true\n"
                + "shared_chars=" + shared.size() + "\ndictionaries=20\nclass_origin=candidate\nconnected_players="
                + (connectedLane ? "1" : "0") + "\nsearch_coverage="
                + (connectedLane ? "connected-player" : "native-cache-and-api")
                + "\nfirst_join_guide_count=" + (connectedLane ? firstJoinGuideCount : "not-run")
                + "\nfirst_join_event_count=" + fixtureJoinEvents
                + "\nfirst_join_new_player=" + (connectedLane ? "true" : "not-run") + "\n");
    }

    private static int countGuides(Player player) {
        int count = 0;
        for (ItemStack item : player.getInventory().getContents()) {
            if (item != null && !item.getType().isAir()) {
                ItemStack single = item.clone();
                single.setAmount(1);
                if (SlimefunGuide.isGuideItem(single)) count += item.getAmount();
            }
        }
        return count;
    }

    private List<?> results(Class<?> search, SlimefunGuideImplementation guide, Player player, String term, boolean pinyin) throws Exception {
        Object group = search.getConstructor(SlimefunGuideImplementation.class, Player.class, String.class, boolean.class)
                .newInstance(guide, player, term, pinyin);
        return (List<?>) search.getField("slimefunItemList").get(group);
    }

    private void result(String status, String details) throws Exception {
        Path destination = Path.of("probe-result.txt");
        Path temporary = Path.of("probe-result.tmp");
        Files.writeString(temporary, "status=" + status + "\nphase=" + phase + "\n" + details);
        Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE);
        getLogger().info("JEG_PINYIN_PROBE_" + status + " phase=" + phase);
    }

    private void fail(Throwable failure) {
        getLogger().log(Level.SEVERE, "JEG_PINYIN_PROBE_FAIL", failure);
        try {
            Files.writeString(Path.of("probe-result.txt"), "status=FAIL\nphase=" + phase + "\n");
        } catch (Exception writingFailure) {
            getLogger().log(Level.SEVERE, "Could not write failed Pinyin probe result", writingFailure);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    @Override
    public JavaPlugin getJavaPlugin() {
        return this;
    }

    @Override
    public String getBugTrackerURL() {
        return "https://github.com/wickidcow/SF_JustEnoughGuide/issues";
    }
}
