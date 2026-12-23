package io.github.displaycustom.ggui;

import io.github.displaycustom.ggui.api.GguiPanelEvent;
import io.github.displaycustom.ggui.api.GguiPanelEvent.CloseReason;
import io.github.displaycustom.ggui.api.GguiService;
import io.github.displaycustom.ggui.api.ControlTypeRegistration;
import io.github.displaycustom.ggui.api.CustomControlType;
import io.github.displaycustom.ggui.api.PanelRegistration;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

public final class GguiPlugin extends JavaPlugin implements Listener, GguiService {
    enum DebugOption {
        ID_TAG("panelIDTag"), INFO("panelInfo");

        final String command;
        DebugOption(String command) { this.command = command; }
    }

    private final Map<UUID, LinkedHashMap<String, Panel>> panels = new HashMap<>();
    private final Map<UUID, EnumSet<DebugOption>> debugOptions = new HashMap<>();
    private final Map<String, Form> forms = new LinkedHashMap<>();
    private final Map<String, RuntimeRegistration> runtimeForms = new LinkedHashMap<>();
    private final Map<NamespacedKey, RuntimeControlType> customTypes = new HashMap<>();
    private final List<Form> itemForms = new ArrayList<>();
    private final Map<String, OpenCommand> openCommands = new LinkedHashMap<>();
    private final Set<Plugin> deregisteringOwners = new HashSet<>();
    private final Set<UUID> handledClicks = new HashSet<>();
    private Map<Panel.Surface, NamespacedKey> defaultSkin = Map.of();
    private Method expandPlaceholders;
    private boolean placeholderErrorLogged;
    private long tick;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        hookPlaceholders();
        seedForms();
        try {
            applyFiles(readForms(getDataFolder(), false, getLogger()::warning));
        } catch (IOException | IllegalArgumentException error) {
            getLogger().warning("加载窗体失败。 " + error.getMessage());
        }
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getServicesManager().register(GguiService.class, this, this, ServicePriority.Normal);
        getServer().getScheduler().runTaskTimer(this, () -> {
            tick++;
            handledClicks.clear();
            for (var entry : List.copyOf(panels.entrySet())) {
                for (Panel panel : List.copyOf(entry.getValue().values())) {
                    if (panel(entry.getKey(), panel.id()) == panel && !panel.tick(tick)) closePanel(panel, CloseReason.OUT_OF_REACH);
                }
                var open = panels.get(entry.getKey());
                if (open == null) continue;
                Target target = target(open);
                for (Panel panel : List.copyOf(open.values())) {
                    panel.updateHover(target != null && target.panel() == panel ? target.hit() : null, tick);
                }
            }
        }, 1, 1);
    }

    private void hookPlaceholders() {
        Plugin papi = getServer().getPluginManager().getPlugin("PlaceholderAPI");
        if (papi == null || !papi.isEnabled()) return;
        try {
            Class<?> api = Class.forName("me.clip.placeholderapi.PlaceholderAPI", true, papi.getClass().getClassLoader());
            expandPlaceholders = api.getMethod("setPlaceholders", OfflinePlayer.class, String.class);
        } catch (ReflectiveOperationException error) {
            getLogger().warning("无法接入 PlaceholderAPI。 " + error.getMessage());
        }
    }

    String expand(Player player, String text) {
        if (expandPlaceholders == null || !text.contains("%")) return text;
        try {
            return (String) expandPlaceholders.invoke(null, player, text);
        } catch (ReflectiveOperationException error) {
            if (!placeholderErrorLogged) {
                placeholderErrorLogged = true;
                getLogger().warning("PlaceholderAPI 解析窗体文字失败。 " + error.getCause());
            }
            return text;
        }
    }

    private void seedForms() {
        File directory = new File(getDataFolder(), "panels");
        if (!directory.exists()) {
            saveResource("panels/default.yml", false);
            saveResource("panels/widgets.yml", false);
            saveResource("panels/desktop.yml", false);
        }
    }

    record FileForms(Map<String, Form> panels, Map<Panel.Surface, NamespacedKey> skin) {}

    static FileForms readForms(File dataFolder, boolean strict, Consumer<String> warning) throws IOException {
        File directory = new File(dataFolder, "panels");
        File[] files = directory.listFiles(file -> file.isFile() &&
            (file.getName().endsWith(".yml") || file.getName().endsWith(".yaml")));
        if (files == null) throw new IOException("无法读取窗体目录 " + directory);
        var config = new YamlConfiguration();
        try {
            config.load(new File(dataFolder, "config.yml"));
        } catch (IOException | InvalidConfigurationException error) {
            throw new IOException("config.yml 读取失败。 " + error.getMessage(), error);
        }
        var defaultSkin = Form.readSkin(config, Map.of());
        var incoming = new LinkedHashMap<String, Form>();
        var itemBindings = new HashSet<Form.ItemBinding>();
        var commandNames = new HashSet<String>();
        Arrays.sort(files, Comparator.comparing(File::getName));
        for (File file : files) {
            String filename = file.getName();
            String id = filename.substring(0, filename.lastIndexOf('.'));
            try {
                var yaml = new YamlConfiguration();
                yaml.load(file);
                Form form = Form.load(id, yaml, defaultSkin);
                validateItem(form);
                if (incoming.containsKey(id)) throw new IllegalArgumentException("重复的窗体 ID " + id);
                if (strict && form.item() != null && !itemBindings.add(form.item())) {
                    throw new IllegalArgumentException("重复的右键物品绑定 " + id);
                }
                if (strict && !form.command().isEmpty() && !commandNames.add(form.command())) {
                    throw new IllegalArgumentException("重复的命令绑定 /" + form.command());
                }
                incoming.put(id, form);
            } catch (IOException | InvalidConfigurationException | IllegalArgumentException error) {
                String detail = filename + " 加载失败。 " + error.getMessage();
                if (strict) throw new IOException(detail, error);
                warning.accept(detail);
            }
        }
        return new FileForms(incoming, defaultSkin);
    }

    private static void validateItem(Form form) {
        if (form.item() != null && (!form.item().material().isItem() || form.item().material().isAir())) {
            throw new IllegalArgumentException("open-item.material 必须是有效物品");
        }
    }

    static void validateBindings(Form candidate, Iterable<Form> forms) {
        for (Form form : forms) {
            if (form.id().equals(candidate.id())) continue;
            if (!candidate.command().isEmpty() && candidate.command().equals(form.command())) {
                throw new IllegalArgumentException("窗体命令 /" + candidate.command() + " 已由 " + form.id() + " 使用");
            }
            if (candidate.item() != null && candidate.item().equals(form.item())) {
                throw new IllegalArgumentException("右键物品绑定已由 " + form.id() + " 使用");
            }
        }
    }

    private void applyFiles(FileForms files) {
        var incoming = new LinkedHashMap<>(files.panels());
        for (RuntimeRegistration registration : runtimeForms.values()) {
            validateBindings(registration.form, incoming.values());
            incoming.put(registration.id(), registration.form);
        }
        var previous = List.copyOf(forms.values());
        unregisterOpenCommands();
        try {
            incoming.values().forEach(this::registerOpenCommand);
        } catch (RuntimeException error) {
            unregisterOpenCommands();
            previous.forEach(this::registerOpenCommand);
            throw error;
        }
        forms.clear();
        forms.putAll(incoming);
        defaultSkin = files.skin();
        rebuildItemBindings();
        getLogger().info("已加载 " + files.panels().size() + " 个文件窗体。");
    }

    private void rebuildItemBindings() {
        itemForms.clear();
        var seen = new HashSet<Form.ItemBinding>();
        for (Form form : forms.values()) {
            if (form.item() == null) continue;
            if (seen.add(form.item())) itemForms.add(form);
            else getLogger().warning("重复的右键物品绑定，跳过 " + form.id());
        }
        itemForms.sort(Comparator.comparing(form -> form.item().model() == null));
    }

    private void registerOpenCommand(Form form) {
        if (form.command().isEmpty()) return;
        var commands = getServer().getCommandMap();
        if (commands.getCommand(form.command()) != null) {
            getLogger().warning("命令 /" + form.command() + " 已存在，跳过窗体 " + form.id() + " 的命令绑定。");
            return;
        }
        String namespace = getName().toLowerCase(Locale.ROOT);
        if (commands.getCommand(namespace + ":" + form.command()) != null) {
            getLogger().warning("命名空间内的命令已存在，跳过窗体 " + form.id() + " 的命令绑定。");
            return;
        }
        OpenCommand command = new OpenCommand(form);
        openCommands.put(form.id(), command);
        commands.register(namespace, command);
    }

    private final class OpenCommand extends Command implements PluginIdentifiableCommand {
        private final Form form;

        OpenCommand(Form form) {
            super(form.command());
            this.form = form;
            setDescription("打开窗体 " + form.id());
            if (!form.permission().isEmpty()) setPermission(form.permission());
        }

        @Override public Plugin getPlugin() { return GguiPlugin.this; }

        @Override public boolean execute(CommandSender sender, String alias, String[] args) {
            if (args.length != 0) sender.sendMessage("用法 /" + alias);
            else requestOpen(sender, form, false);
            return true;
        }

        @Override public List<String> tabComplete(CommandSender sender, String alias, String[] args) { return List.of(); }
    }

    @Override
    public void onDisable() {
        getServer().getServicesManager().unregisterAll(this);
        unregisterOpenCommands();
        forms.clear();
        runtimeForms.clear();
        customTypes.clear();
        itemForms.clear();
        handledClicks.clear();
        debugOptions.clear();
        closePanels(panel -> true, CloseReason.PLUGIN_DISABLED);
    }

    private void unregisterOpenCommands() {
        for (String id : List.copyOf(openCommands.keySet())) unregisterOpenCommand(id);
    }

    private void unregisterOpenCommand(String id) {
        OpenCommand command = openCommands.remove(id);
        if (command == null) return;
        var commands = getServer().getCommandMap();
        String namespace = getName().toLowerCase(Locale.ROOT);
        var known = commands.getKnownCommands();
        String name = command.getName();
        if (known.get(name) == command) known.remove(name);
        String qualified = namespace + ":" + name;
        if (known.get(qualified) == command) known.remove(qualified);
        command.unregister(commands);
    }

    private void closePanels(Predicate<Panel> match, CloseReason reason) {
        var snapshot = panels.values().stream().flatMap(open -> open.values().stream()).toList();
        for (Panel panel : snapshot) if (match.test(panel)) closePanel(panel, reason);
    }

    boolean closePanel(Panel panel, CloseReason reason) {
        UUID id = panel.player().getUniqueId();
        var open = panels.get(id);
        if (open == null || !open.remove(panel.id(), panel)) return false;
        if (open.isEmpty()) panels.remove(id, open);
        dispose(panel, reason);
        return true;
    }

    private int closePlayerPanels(Player player, CloseReason reason) {
        var open = panels.remove(player.getUniqueId());
        if (open == null) return 0;
        open.reversed().values().forEach(panel -> dispose(panel, reason));
        return open.size();
    }

    private void dispose(Panel panel, CloseReason reason) {
        panel.remove();
        if (panel.announced) getServer().getPluginManager().callEvent(new GguiPanelEvent(panel.player(), panel.id(), reason));
    }

    private static void requireMainThread() {
        if (!Bukkit.isPrimaryThread()) throw new IllegalStateException("GguiService requires the Paper server thread");
    }

    private static boolean allowed(Player player, Form form) {
        return form.permission().isEmpty() || player.hasPermission(form.permission());
    }

    @Override
    public boolean open(Player player, String panelId) {
        requireMainThread();
        Form form = forms.get(panelId);
        return form != null && allowed(player, form) && openForm(player, form);
    }

    @Override
    public boolean openAt(Player player, String panelId, Location anchor) {
        requireMainThread();
        Form form = forms.get(panelId);
        return form != null && allowed(player, form) && openForm(player, form, java.util.Objects.requireNonNull(anchor));
    }

    private boolean openForm(Player player, Form form) {
        return openForm(player, form, null);
    }

    private boolean openForm(Player player, Form form, Location anchor) {
        if (!isEnabled() || !player.isOnline() || player.isDead() || player.getGameMode() == GameMode.SPECTATOR) return false;
        UUID id = player.getUniqueId();
        var open = panels.get(id);
        Panel existing = open == null ? null : open.get(form.id());
        Panel panel;
        if (anchor == null) {
            var obstacles = open == null ? List.<Panel>of() : open.values().stream().filter(other -> other != existing).toList();
            panel = Panel.open(this, player, form, obstacles);
        } else {
            panel = Panel.openAt(this, player, form, anchor);
        }
        if (panel == null) return false;
        if (forms.get(form.id()) != form || panel(id, form.id()) != existing) {
            panel.remove();
            return false;
        }
        open = panels.computeIfAbsent(id, ignored -> new LinkedHashMap<>());
        Panel previous = focused(open);
        open.putLast(form.id(), panel);
        if (previous != null && previous != existing) previous.releasePointer();
        if (existing != null) dispose(existing, CloseReason.REPLACED);
        if (panel(id, form.id()) != panel) return false;
        panel.announced = true;
        getServer().getPluginManager().callEvent(new GguiPanelEvent(player, panel.id(), null));
        return panel(id, form.id()) == panel;
    }

    @Override
    public boolean close(Player player) {
        requireMainThread();
        Panel panel = focused(panels.get(player.getUniqueId()));
        return panel != null && closePanel(panel, CloseReason.API);
    }

    @Override
    public boolean close(Player player, String panelId) {
        requireMainThread();
        Panel panel = panel(player.getUniqueId(), panelId);
        return panel != null && closePanel(panel, CloseReason.API);
    }

    @Override
    public int closeAll(Player player) {
        requireMainThread();
        return closePlayerPanels(player, CloseReason.API);
    }

    @Override
    public List<String> openPanels(Player player) {
        requireMainThread();
        var open = panels.get(player.getUniqueId());
        return open == null ? List.of() : List.copyOf(open.reversed().keySet());
    }

    @Override
    public boolean focus(Player player, String panelId) {
        requireMainThread();
        Panel panel = panel(player.getUniqueId(), panelId);
        if (panel == null) return false;
        focus(panel);
        return panel(player.getUniqueId(), panelId) == panel;
    }

    private Panel panel(UUID playerId, String panelId) {
        var open = panels.get(playerId);
        return open == null ? null : open.get(panelId);
    }

    private static Panel focused(LinkedHashMap<String, Panel> open) {
        var last = open == null ? null : open.lastEntry();
        return last == null ? null : last.getValue();
    }

    private void focus(Panel panel) {
        var open = panels.get(panel.player().getUniqueId());
        if (open == null || open.get(panel.id()) != panel) return;
        Panel previous = focused(open);
        if (previous == panel) return;
        open.putLast(panel.id(), panel);
        if (previous != null) previous.releasePointer();
    }

    @Override
    public Set<String> panelIds() {
        requireMainThread();
        return Set.copyOf(forms.keySet());
    }

    @Override
    public PanelRegistration register(Plugin owner, String name, ConfigurationSection definition) {
        requireMainThread();
        if (!isEnabled() || !owner.isEnabled() || deregisteringOwners.contains(owner)) {
            throw new IllegalStateException("GGUI and the owner plugin must be enabled");
        }
        var key = new NamespacedKey(owner, name);
        if (forms.containsKey(key.toString())) throw new IllegalArgumentException("Panel already registered: " + key);
        var registration = new RuntimeRegistration(owner, key, Form.runtime(key, definition, defaultSkin));
        replaceRuntimeCommand(null, registration.form);
        forms.put(registration.id(), registration.form);
        runtimeForms.put(registration.id(), registration);
        rebuildItemBindings();
        if (!registration.form.command().isEmpty()) updatePlayerCommands();
        return registration;
    }

    private void replaceRuntimeCommand(Form previous, Form next) {
        validateItem(next);
        validateBindings(next, forms.values());
        if (!next.command().isEmpty()) {
            var commands = getServer().getCommandMap();
            Command plain = commands.getCommand(next.command());
            Command qualified = commands.getCommand(getName().toLowerCase(Locale.ROOT) + ":" + next.command());
            OpenCommand own = openCommands.get(next.id());
            if ((plain != null && plain != own) || (qualified != null && qualified != own)) {
                throw new IllegalArgumentException("Command already registered: /" + next.command());
            }
        }
        unregisterOpenCommand(next.id());
        try {
            registerOpenCommand(next);
        } catch (RuntimeException error) {
            unregisterOpenCommand(next.id());
            if (previous != null) registerOpenCommand(previous);
            throw error;
        }
    }

    private void updatePlayerCommands() {
        for (Player player : getServer().getOnlinePlayers()) player.updateCommands();
    }

    private final class RuntimeRegistration implements PanelRegistration {
        private final Plugin owner;
        private final NamespacedKey key;
        private Form form;

        RuntimeRegistration(Plugin owner, NamespacedKey key, Form form) {
            this.owner = owner;
            this.key = key;
            this.form = form;
        }

        @Override public String id() { return key.toString(); }

        @Override
        public boolean isRegistered() {
            requireMainThread();
            return runtimeForms.get(id()) == this;
        }

        @Override
        public void update(ConfigurationSection definition) {
            if (!isRegistered() || !owner.isEnabled() || deregisteringOwners.contains(owner)) {
                throw new IllegalStateException("Panel is no longer available: " + id());
            }
            Form previous = form;
            Form next = Form.runtime(key, definition, defaultSkin);
            replaceRuntimeCommand(previous, next);
            form = next;
            forms.put(id(), next);
            rebuildItemBindings();
            if (!previous.command().isEmpty() || !next.command().isEmpty()) updatePlayerCommands();
            closePanels(panel -> panel.id().equals(id()), CloseReason.UPDATED);
        }

        @Override
        public void close() {
            requireMainThread();
            if (!runtimeForms.remove(id(), this)) return;
            unregisterOpenCommand(id());
            forms.remove(id(), form);
            rebuildItemBindings();
            if (!form.command().isEmpty()) updatePlayerCommands();
            closePanels(panel -> panel.id().equals(id()), CloseReason.UNREGISTERED);
        }
    }

    @Override
    public Optional<String> activePanel(Player player) {
        requireMainThread();
        Panel panel = focused(panels.get(player.getUniqueId()));
        return panel == null ? Optional.empty() : Optional.of(panel.id());
    }

    @Override
    public Optional<ItemStack> itemAt(Player player, String controlId, int slot) {
        return itemAt(player, null, controlId, slot);
    }

    @Override
    public Optional<ItemStack> itemAt(Player player, String panelId, String controlId, int slot) {
        requireMainThread();
        Panel panel = lookup(player, panelId);
        return panel == null ? Optional.empty() : panel.itemAt(controlId, slot);
    }

    @Override
    public Optional<ControlState> control(Player player, String controlId) {
        return control(player, null, controlId);
    }

    @Override
    public Optional<ControlState> control(Player player, String panelId, String controlId) {
        requireMainThread();
        Panel panel = lookup(player, panelId);
        return panel == null ? Optional.empty() : panel.control(controlId);
    }

    @Override
    public boolean updateControl(Player player, String controlId, ControlUpdate update) {
        return updateControl(player, null, controlId, update);
    }

    @Override
    public boolean updateControl(Player player, String panelId, String controlId, ControlUpdate update) {
        requireMainThread();
        Panel panel = lookup(player, panelId);
        return panel != null && panel.updateControl(controlId, update);
    }

    @Override
    public void updateControls(Player player, Map<String, ControlUpdate> updates) {
        updateControls(player, null, updates);
    }

    @Override
    public void updateControls(Player player, String panelId, Map<String, ControlUpdate> updates) {
        requireMainThread();
        Panel panel = lookup(player, panelId);
        if (panel != null) panel.updateControls(updates);
    }

    @Override
    public Optional<PanelView> view(Player player) {
        return view(player, null);
    }

    @Override
    public Optional<PanelView> view(Player player, String panelId) {
        requireMainThread();
        Panel panel = lookup(player, panelId);
        return panel == null ? Optional.empty() : Optional.of(panel.view());
    }

    private Panel lookup(Player player, String panelId) {
        var open = panels.get(player.getUniqueId());
        if (open == null) return null;
        return panelId == null ? focused(open) : open.get(panelId);
    }

    @Override
    public ControlTypeRegistration registerControlType(Plugin owner, String name, CustomControlType type) {
        requireMainThread();
        if (!isEnabled() || !owner.isEnabled() || deregisteringOwners.contains(owner)) {
            throw new IllegalStateException("GGUI and the owner plugin must be enabled");
        }
        var id = new NamespacedKey(owner, name);
        var registered = new RuntimeControlType(owner, id, java.util.Objects.requireNonNull(type));
        if (customTypes.putIfAbsent(id, registered) != null) {
            throw new IllegalArgumentException("Custom control already registered: " + id);
        }
        return registered;
    }

    CustomControlType customType(NamespacedKey id) {
        var registered = customTypes.get(id);
        return registered != null && registered.owner.isEnabled() ? registered.type : null;
    }

    @Override
    public Set<NamespacedKey> customControlTypes() {
        requireMainThread();
        return Set.copyOf(customTypes.keySet());
    }

    @Override
    public boolean addControl(Player player, String panelId, String controlId, ConfigurationSection definition) {
        requireMainThread();
        Panel panel = lookup(player, panelId);
        if (panel == null) return false;
        panel.addControl(controlId, definition);
        return true;
    }

    @Override
    public boolean removeControl(Player player, String panelId, String controlId) {
        requireMainThread();
        Panel panel = lookup(player, panelId);
        return panel != null && panel.removeControl(controlId);
    }

    private final class RuntimeControlType implements ControlTypeRegistration {
        private final Plugin owner;
        private final NamespacedKey id;
        private final CustomControlType type;

        private RuntimeControlType(Plugin owner, NamespacedKey id, CustomControlType type) {
            this.owner = owner;
            this.id = id;
            this.type = type;
        }

        @Override public NamespacedKey id() { return id; }

        @Override public boolean isRegistered() {
            requireMainThread();
            return customTypes.get(id) == this;
        }

        @Override public void close() {
            requireMainThread();
            customTypes.remove(id, this);
        }
    }

    private void requestOpen(CommandSender sender, Form form, boolean admin) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("请在游戏内打开窗体。");
        } else if (!admin && !allowed(player, form)) {
            player.sendMessage(Component.text("你没有打开此窗体的权限。"));
        } else if (!openForm(player, form)) {
            player.sendMessage(Component.text("请在有足够空间的位置打开窗体。"));
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("displaycustom.ggui.admin")) return true;
        if (args.length == 2 && args[0].equalsIgnoreCase("debug")) {
            for (DebugOption option : DebugOption.values()) {
                if (!option.command.equalsIgnoreCase(args[1])) continue;
                if (sender instanceof Player player) toggleDebug(player, option);
                else sender.sendMessage("请在游戏内切换个人调试选项。");
                return true;
            }
            return false;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            try {
                applyFiles(readForms(getDataFolder(), true, getLogger()::warning));
            } catch (IOException | RuntimeException error) {
                String detail = "重载失败，继续使用当前窗体配置。 " + error.getMessage();
                sender.sendMessage(Component.text(detail));
                if (sender instanceof Player) getLogger().warning(detail);
                return true;
            }
            closePanels(panel -> !runtimeForms.containsKey(panel.id()), CloseReason.RELOAD);
            updatePlayerCommands();
            sender.sendMessage(Component.text("已重载 " + forms.size() + " 个窗体。"));
            return true;
        }
        if (args.length != 2 || !args[0].equalsIgnoreCase("open")) return false;
        Form form = forms.get(args[1]);
        if (form == null) sender.sendMessage("找不到窗体 " + args[1]);
        else requestOpen(sender, form, true);
        return true;
    }

    private void toggleDebug(Player player, DebugOption option) {
        UUID id = player.getUniqueId();
        var options = debugOptions.computeIfAbsent(id, ignored -> EnumSet.noneOf(DebugOption.class));
        boolean enabled = options.add(option);
        if (!enabled) options.remove(option);
        if (options.isEmpty()) debugOptions.remove(id);
        var open = panels.get(id);
        if (open != null) List.copyOf(open.values()).forEach(Panel::refreshDebug);
        player.sendMessage(Component.text(option.command + (enabled ? " 已开启。" : " 已关闭。")));
    }

    boolean debugEnabled(Player player, DebugOption option) {
        var options = debugOptions.get(player.getUniqueId());
        return options != null && options.contains(option) && player.hasPermission("displaycustom.ggui.admin");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("displaycustom.ggui.admin")) return List.of();
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            return List.of("open", "reload", "debug").stream().filter(subcommand -> subcommand.startsWith(prefix)).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("open")) {
            return forms.keySet().stream().filter(id -> id.startsWith(args[1])).sorted().toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("debug")) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            return Arrays.stream(DebugOption.values()).map(option -> option.command)
                .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
        }
        return List.of();
    }

    private record Target(Panel panel, Panel.Hit hit) {}

    private static Target target(LinkedHashMap<String, Panel> open) {
        Panel focus = focused(open);
        if (focus == null) return null;
        var eye = focus.player().getEyeLocation();
        if (focus.capturesPointer()) return new Target(focus, focus.hit(eye));
        Target best = null;
        for (Panel panel : open.reversed().values()) {
            Panel.Hit hit = panel.hit(eye);
            if (hit != null && (best == null || hit.distance() < best.hit().distance())) best = new Target(panel, hit);
        }
        return best;
    }

    private boolean panelClick(Player player, boolean left) {
        UUID id = player.getUniqueId();
        if (handledClicks.contains(id)) return true;
        Target target = target(panels.get(id));
        if (target == null) return false;
        Panel panel = target.panel();
        handledClicks.add(id);
        focus(panel);
        if (panel(id, panel.id()) == panel) panel.click(target.hit(), left, tick);
        return true;
    }

    private boolean rightClick(Player player, ItemStack item) {
        if (panelClick(player, false)) return true;
        for (Form form : itemForms) {
            if (form.item().matches(item) && allowed(player, form)) {
                handledClicks.add(player.getUniqueId());
                requestOpen(player, form, false);
                return true;
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void interact(PlayerInteractEvent event) {
        EquipmentSlot hand = event.getHand();
        if (hand == null) return;
        Player player = event.getPlayer();
        if (event.getAction().isRightClick()) {
            if (rightClick(player, event.getItem())) event.setCancelled(true);
        } else if (event.getAction().isLeftClick() && hand == EquipmentSlot.HAND) {
            if (panelClick(player, true)) event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void interactEntity(PlayerInteractEntityEvent event) {
        Player player = event.getPlayer();
        if (rightClick(player, player.getInventory().getItem(event.getHand()))) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void interactAtEntity(PlayerInteractAtEntityEvent event) {
        interactEntity(event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void attack(PrePlayerAttackEntityEvent event) {
        if (panelClick(event.getPlayer(), true)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void scroll(PlayerItemHeldEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        Target target = target(panels.get(id));
        if (target == null || !target.panel().acceptsScroll(target.hit())) return;
        Panel panel = target.panel();
        focus(panel);
        int difference = event.getNewSlot() - event.getPreviousSlot();
        event.setCancelled(true);
        if (panel(id, panel.id()) == panel && panel.acceptsScroll(target.hit())) {
            panel.scroll(target.hit(), Math.floorMod(difference + 4, 9) - 4);
        }
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) {
        debugOptions.remove(event.getPlayer().getUniqueId());
        closePlayerPanels(event.getPlayer(), CloseReason.PLAYER_QUIT);
    }

    @EventHandler
    public void changeWorld(PlayerChangedWorldEvent event) { closePlayerPanels(event.getPlayer(), CloseReason.WORLD_CHANGED); }

    @EventHandler
    public void death(PlayerDeathEvent event) { closePlayerPanels(event.getEntity(), CloseReason.PLAYER_DIED); }

    @EventHandler
    public void ownerDisabled(PluginDisableEvent event) {
        Plugin owner = event.getPlugin();
        if (owner == this) return;
        deregisteringOwners.add(owner);
        try {
            customTypes.values().removeIf(registration -> registration.owner == owner);
            for (RuntimeRegistration registration : List.copyOf(runtimeForms.values())) {
                if (registration.owner == owner) registration.close();
            }
        } finally {
            deregisteringOwners.remove(owner);
        }
    }
}
