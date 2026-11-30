package com.mcmiddleearth.minigames.game;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.core.HandedOutItems;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.scoreboard.WerewolfGameScoreboard;
import com.mcmiddleearth.minigames.text.LegacyText;
import com.mcmiddleearth.minigames.text.Messages;
import com.mcmiddleearth.minigames.werewolf.WerewolfRoles;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.boss.BossBar;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Werewolf (games.md §3.6). The manager picks the roles on the role screens ({@code /game config}), the confirm
 * gives them out at random among the living players, and {@code /game start} hands each player a book with their role
 * in hotbar slot 5 and a will to write in slot 6. The players suggest and vote; the manager puts players up for a
 * vote, pardons, eliminates and revives them. There is no winner and no result: the host decides.
 * <p>
 * Players are kept by UUID (fix 1.14), so the rules apply to the player who rejoined. The role screens belong to the
 * game and are recognised by their holder, never by their title (fix 1.15). The confirm refuses more roles than there
 * are living players, and the assignment can't loop (fix 1.18). What the game changes on a player is put back by
 * their snapshot (fix 1.16): the game mode, the silent flag and the invisibility of the dead. Every item the game
 * hands out is marked (R22): the skull of the dead, the role book, the will, the role info book and the screens'
 * buttons. What the skull and the books replace is held by the game and put back when the player leaves the game or
 * quits the server, so nothing is destroyed (R36); slots 5 and 6 are not declared in {@link #slotsUsed()}, as only the
 * players with a role get the books. A revive lists a player once (R23). Werewolf records nothing at its end, so a
 * server stop and a manager-offline end close it as {@code /game end} does (R45).
 *
 * @author Jubo
 */
public class WerewolfGame extends AbstractGame implements Listener {

    /** The hotbar slots of the role book and the will. */
    private static final int ROLE_SLOT = 5;
    private static final int WILL_SLOT = 6;

    private static final String SCREEN_TITLE = "Configuration";
    private static final int SCREEN_SIZE = 54;
    private static final int ROLES_PER_PAGE = 45;
    private static final int LAST_PAGE_SLOT = 45;
    private static final int BACK_SLOT = 48;
    private static final int HEADS_SLOT = 49;
    private static final int CONFIRM_SLOT = 50;
    private static final int NEXT_PAGE_SLOT = 53;

    /** The role categories of the first screen, with their slots there. An enum, not static lists (R7). */
    private enum Category {
        WOLF("Wolf", 20),
        VILLAGE("Village", 22),
        OTHER("Other", 24);

        /** The name on the button and in werewolfConfig.yml. */
        private final String title;
        private final int slot;

        Category(String title, int slot) {
            this.title = title;
            this.slot = slot;
        }

        /** The category whose button is in the slot, or null. */
        private static Category inSlot(int slot) {
            for(Category category : values()) {
                if(category.slot == slot) {
                    return category;
                }
            }
            return null;
        }
    }

    private final BossBar bar;

    /** The game's creator, whom 2.6.3 kept as its manager: they put players up for a vote and see the roles. */
    private final UUID creator;

    private UUID votee;
    private boolean upForVote = false;

    /** Set by the role screen: joining is closed from then on. */
    private boolean started = false;

    /** The living players, never the manager, in the order they joined or came back. */
    private final Set<UUID> alive = new LinkedHashSet<>();
    private final Set<UUID> eliminated = new LinkedHashSet<>();
    private final Set<UUID> voted = new HashSet<>();

    private final WerewolfRoles roles;

    /** How many of each role the manager chose. */
    private final Map<String,Integer> roleCount = new HashMap<>();
    /** The role each player was given at a confirm, null for a player left without one. */
    private final Map<UUID,String> assignedRole = new LinkedHashMap<>();
    /** The players who were away at the start: their books wait for their next join. */
    private final Set<UUID> booksOwed = new HashSet<>();
    /** The living players at the last confirm that gave the roles out, or null before the first one. */
    private Set<UUID> confirmedFor = null;

    /** What the skull replaced on a dead player's head. */
    private final Map<UUID,ItemStack> takenHelmet = new HashMap<>();
    /** What the books replaced in slots 5 and 6. */
    private final Map<UUID,Map<Integer,ItemStack>> takenSlots = new HashMap<>();

    /** What the game does to the Dynmap map; a test replaces it to see the calls (Dynmap is absent in tests). */
    private MapVisibility map = MiniGamesPlugin.getPluginInstance().mapVisibility();

    void setMapVisibility(MapVisibility map) {
        this.map = map;
    }

    /** How the books get their text; a test replaces it (MockBukkit can't write a book's components). */
    private BookText bookText = BookText.PAPER;

    void setBookText(BookText bookText) {
        this.bookText = bookText;
    }

    public WerewolfGame(Player manager, String name){
        super(manager,name,GameType.WEREWOLF,new WerewolfGameScoreboard());
        this.creator = manager.getUniqueId();
        lifecycle().listen(this);

        setTeleportAllowed(false);
        setFlightAllowed(true);
        setGm2Forced(false);
        setCollision(true);
        setGlow(false);

        this.roles = new WerewolfRoles();
        for(String role : roles.getRoles().keySet()){
            roleCount.put(role,0);
        }

        BossBar bar = getBossBar();
        // Bukkit's bar takes a § string (R31)
        bar.setTitle(LegacyText.toSection(Component.text("Werewolf", NamedTextColor.YELLOW)));
        bar.setProgress(1.0);
        bar.setVisible(true);
        this.bar = bar;
    }

    /**
     * Writes a book's title, author and page. Paper takes them as components; MockBukkit's book can't (its component
     * methods throw), so a test puts in one that keeps the text where the test can read it.
     */
    interface BookText {
        void write(BookMeta meta, Component title, Component author, Component page);

        BookText PAPER = (meta, title, author, page) -> {
            meta.title(title);
            meta.author(author);
            meta.addPages(page);
        };
    }

    private static Messages messages() {
        return MiniGamesPlugin.getPluginInstance().messages();
    }

    private WerewolfGameScoreboard scoreboard() {
        return (WerewolfGameScoreboard) getBoard();
    }

    /** Text from the roles file, which may carry § colours, as 2.6.3's String book pages and item names showed them. */
    private static Component stored(String text) {
        return LegacyText.fromSection(text);
    }

    private boolean isManager(UUID player) {
        return getManager() != null && getManager().getUniqueId().equals(player);
    }

    private static String name(UUID player) {
        return Bukkit.getOfflinePlayer(player).getName();
    }

    private static List<String> names(Set<UUID> players) {
        List<String> names = new ArrayList<>();
        for(UUID player : players) {
            names.add(name(player));
        }
        return names;
    }

    /**
     * Hands out the books of the roles given at the last confirm. A player who is away gets them on their return. The
     * game refuses to start (spec 1.18) before a confirm, and when the living players changed since the confirm (an
     * elimination, a revive, a leave): 2.6.3 started with the roles of an earlier confirm, so a player eliminated since
     * was handed a role, and a role could be held twice. The manager is told why.
     */
    public void start(Player manager){
        if(confirmedFor == null) {
            sendNoRolesYet(manager);
            return;
        }
        if(!confirmedFor.equals(alive)) {
            sendLivingChanged(manager);
            return;
        }
        scoreboard().start();
        for(UUID id : alive) {
            Player player = Bukkit.getPlayer(id);
            if(player == null) {
                booksOwed.add(id);
            } else {
                handOutBooks(player, assignedRole.get(id));
            }
        }
        sendGameStartMessage();
    }

    public void eliminate(Player player){
        UUID id = player.getUniqueId();
        if(id.equals(votee)){
            scoreboard().reset();
            voted.clear();
            upForVote = false;
        }
        putOnSkull(player);
        player.setSilent(false);
        player.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, Integer.MAX_VALUE, 15));
        eliminated.add(id);
        alive.remove(id);
        sendPlayerEliminated(player);
    }

    /** What a revive did. */
    public enum Revival {
        REVIVED,
        /** Refused: the player is a player of another game. */
        IN_ANOTHER_GAME,
        /** Refused: the player manages another game. */
        MANAGER_OF_ANOTHER_GAME
    }

    /**
     * Brings the player back (R23). A player of the game is set up again where they stand in it, and is never listed
     * a second time; 2.6.3 ran addPlayer again, which listed them twice and doubled the player count. A dead player is
     * alive again: the skull and the invisibility come off. A player who is in no game is added to it, as in 2.6.3,
     * with {@code /game join}'s guards (fix 2.1, R46): a player or the manager of another game is refused and left
     * alone, and a spectator stops spectating first.
     */
    public Revival Revive(Player player){
        UUID id = player.getUniqueId();
        Optional<AbstractGame> theirs = MiniGamesPlugin.getPluginInstance().games().gameOf(id);
        if(theirs.isPresent() && theirs.get() != this) {
            return Revival.IN_ANOTHER_GAME;
        }
        for(AbstractGame game : MiniGamesPlugin.getPluginInstance().games().all()) {
            if(game != this && game.getManager() != null && game.getManager().getUniqueId().equals(id)) {
                return Revival.MANAGER_OF_ANOTHER_GAME;
            }
        }
        boolean wasDead = eliminated.remove(id);
        if(isInGame(id)) {
            if(wasDead) {
                takeOffDeath(player);
            }
            setUp(player);
        } else {
            PluginData.stopSpectating(player);
            addPlayer(player);
        }
        Player manager = Bukkit.getPlayer(creator);
        if(manager != null) {
            sendPlayerRevived(manager,player);
        }
        return Revival.REVIVED;
    }

    public void pardon(){
        scoreboard().reset();
        voted.clear();
        upForVote = false;
        // 2.6.3 threw here when nobody was up for a vote
        if(votee != null) {
            sendPlayerPardoned(name(votee));
        }
        votee = null;
    }

    public void putUpVote(Player player){
        votee = player.getUniqueId();
        upForVote = true;
        scoreboard().putUpForVote(player.getName());
        voted.clear();
        sendPutUpForVoteMessage(player);
    }

    public void suggest(CommandSender cs, Player player){
        if(!(cs instanceof Player voter)) {
            return;
        }
        UUID id = voter.getUniqueId();
        if(eliminated.contains(id)) {
            sendYouAreDead(cs);
        } else if(id.equals(creator)) {
            putUpVote(player);
        } else if(player.getUniqueId().equals(creator)) {
            sendVoteManager(cs);
        } else if(eliminated.contains(player.getUniqueId())) {
            sendAlreadyEliminatedMessage(cs);
        } else if(voted.contains(id)) {
            sendAlreadyVotedMessage(cs);
        } else {
            scoreboard().suggest(player.getName());
            voted.add(id);
            sendSuggestionMessage(player, cs);
        }
    }

    public void vote(CommandSender cs,boolean bool){
        if(!(cs instanceof Player voter)) {
            return;
        }
        UUID id = voter.getUniqueId();
        if(eliminated.contains(id)) {
            sendYouAreDead(cs);
        } else if(id.equals(votee)) {
            sendVoteYourselfMessage(cs);
        } else if(!upForVote) {
            sendYouCantDoThisMessage(cs);
        } else if(voted.contains(id)) {
            sendAlreadyVotedMessage(cs);
        } else {
            scoreboard().vote(bool);
            voted.add(id);
            sendVoteMessage(bool, voter);
        }
    }

    private int rolesChosen() {
        int chosen = 0;
        for(int count : roleCount.values()) {
            chosen += count;
        }
        return chosen;
    }

    /** The living players left without a role: the screens' head counter, worked out from the game as it is now. */
    private int heads() {
        return alive.size() - rolesChosen();
    }

    /**
     * Gives the chosen roles out at random among the living players, or nothing when there are more roles than living
     * players (fix 1.18). 2.6.3 drew players at random until it found one without a role, which never ended once there
     * were more roles than players, and its head counter could say otherwise after an elimination or a revive. A
     * player given no role is listed with null, and a player who isn't alive keeps the role of an earlier confirm, as
     * in 2.6.3.
     */
    private boolean assignRoles() {
        List<UUID> players = new ArrayList<>(alive);
        if(rolesChosen() > players.size()) {
            return false;
        }
        Collections.shuffle(players);
        for(UUID player : alive) {
            assignedRole.put(player, null);
        }
        int next = 0;
        for(Map.Entry<String,Integer> role : roleCount.entrySet()) {
            for(int j = 0; j < role.getValue(); j++) {
                assignedRole.put(players.get(next++), role.getKey());
            }
        }
        return true;
    }

    /** The role book in slot 5 and the will in slot 6. What the player had there is held until they leave. */
    private void handOutBooks(Player player, String role){
        Map<String,Object> descriptions = roles.getRoles();
        putInSlot(player, ROLE_SLOT, writtenBook(role == null ? null : stored(role),
                String.valueOf(descriptions.get(role))));
        ItemStack will = new ItemStack(Material.WRITABLE_BOOK);
        ItemMeta willMeta = will.getItemMeta();
        willMeta.displayName(Component.text("Will"));
        will.setItemMeta(willMeta);
        putInSlot(player, WILL_SLOT, HandedOutItems.mark(will));
        sendGivingBooksMessage(player, role);
    }

    /** A marked written book by "Minigame"; the description's {@code <br>} are line breaks. */
    private ItemStack writtenBook(Component title, String description) {
        ItemStack book = new ItemStack(Material.WRITTEN_BOOK);
        BookMeta meta = (BookMeta) book.getItemMeta();
        bookText.write(meta, title, Component.text("Minigame"), stored(description.replace("<br>", "\n")));
        book.setItemMeta(meta);
        return HandedOutItems.mark(book);
    }

    /** Gives the player the info book of the role ({@code /game roleinfo}); false when there is no such role. */
    public boolean sendRoleBook(Player player,String roleName){
        Map<String,Object> descriptions = roles.getRoles();
        if(!descriptions.containsKey(roleName)){
            return false;
        }
        player.getInventory().addItem(writtenBook(stored("Info: "+roleName), String.valueOf(descriptions.get(roleName))));
        return true;
    }

    /** Puts the game's item in the slot. What the player had there is held; a later item never replaces what is held. */
    private void putInSlot(Player player, int slot, ItemStack item) {
        PlayerInventory inventory = player.getInventory();
        ItemStack there = inventory.getItem(slot);
        inventory.setItem(slot, item);
        if(isOwn(there)) {
            Map<Integer,ItemStack> held = takenSlots.computeIfAbsent(player.getUniqueId(), id -> new HashMap<>());
            if(held.putIfAbsent(slot, there.clone()) != null) {
                store(player, there);
            }
        }
    }

    /** A dead player wears the skull. Their own helmet is held, and goes back on when they leave. */
    private void putOnSkull(Player player) {
        PlayerInventory inventory = player.getInventory();
        ItemStack worn = inventory.getHelmet();
        inventory.setHelmet(HandedOutItems.mark(new ItemStack(Material.SKELETON_SKULL)));
        if(isOwn(worn) && takenHelmet.putIfAbsent(player.getUniqueId(), worn.clone()) != null) {
            store(player, worn);
        }
    }

    /** A revived player: the helmet held goes back on in place of the skull, and the invisibility ends. */
    private void takeOffDeath(Player player) {
        PlayerInventory inventory = player.getInventory();
        ItemStack held = takenHelmet.remove(player.getUniqueId());
        ItemStack worn = inventory.getHelmet();
        if(held != null || HandedOutItems.isMarked(worn)) {
            inventory.setHelmet(held);
            if(isOwn(worn)) {
                store(player, worn);
            }
        }
        player.removePotionEffect(PotionEffectType.INVISIBILITY);
    }

    /**
     * Puts back what the game holds for the player: the helmet under the skull, and the items the books replaced.
     * What the player keeps in those places of their own by then moves into the inventory. The skull is dropped (it
     * goes on again when a dead player comes back). The books are dropped too when the player leaves the game, as the
     * snapshot would take them back; when they only quit the server, the books move to a free slot, so a will written
     * in the game survives the relog. Without a free slot a book is lost, never an item of the player's own.
     */
    private void giveBack(Player player, boolean keepBooks) {
        PlayerInventory inventory = player.getInventory();
        List<ItemStack> own = new ArrayList<>();
        List<ItemStack> books = new ArrayList<>();
        ItemStack helmet = takenHelmet.remove(player.getUniqueId());
        if(helmet != null) {
            ItemStack worn = inventory.getHelmet();
            inventory.setHelmet(helmet);
            if(isOwn(worn)) {
                own.add(worn);
            }
        }
        Map<Integer,ItemStack> slots = takenSlots.remove(player.getUniqueId());
        if(slots != null) {
            for(Map.Entry<Integer,ItemStack> slot : slots.entrySet()) {
                ItemStack there = inventory.getItem(slot.getKey());
                inventory.setItem(slot.getKey(), slot.getValue());
                if(isOwn(there)) {
                    own.add(there);
                } else if(keepBooks && !isEmpty(there)) {
                    books.add(there);
                }
            }
        }
        for(ItemStack item : own) {
            store(player, item);
        }
        for(ItemStack book : books) {
            int free = freeSlot(inventory);
            if(free >= 0) {
                inventory.setItem(free, book);
            }
        }
    }

    /** Into the inventory, or at the player's feet when it is full. */
    private static void store(Player player, ItemStack item) {
        for(ItemStack left : player.getInventory().addItem(item).values()) {
            player.getWorld().dropItem(player.getLocation(), left);
        }
    }

    private static int freeSlot(PlayerInventory inventory) {
        int size = inventory.getStorageContents().length;
        for(int slot = 0; slot < size; slot++) {
            if(isEmpty(inventory.getItem(slot))) {
                return slot;
            }
        }
        return -1;
    }

    private static boolean isEmpty(ItemStack item) {
        return item == null || item.getType().isAir() || item.getAmount() <= 0;
    }

    /** An item of the player's own: there, and not one the game handed out. */
    private static boolean isOwn(ItemStack item) {
        return !isEmpty(item) && !HandedOutItems.isMarked(item);
    }

    // ---------------------------------------------------------------- role screens

    /** A role screen of this game. The game owns it, so its clicks are matched by holder, not by title (fix 1.15). */
    private static final class RoleScreen implements InventoryHolder {
        private final WerewolfGame game;
        /** The category of a role page, or null for the first screen. */
        private final String category;
        private final int page;
        /** The role in each slot of a role page. */
        private final Map<Integer,String> roleSlots = new HashMap<>();
        private Inventory inventory;

        private RoleScreen(WerewolfGame game, String category, int page) {
            this.game = game;
            this.category = category;
            this.page = page;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    public void Configuration(Player player){
        this.started = true;
        openFirstScreen(player);
    }

    private Inventory newScreen(RoleScreen screen) {
        Inventory inventory = Bukkit.createInventory(screen, SCREEN_SIZE, Component.text(SCREEN_TITLE));
        screen.inventory = inventory;
        inventory.setItem(CONFIRM_SLOT, button(Material.SLIME_BALL, Component.text("confirm")));
        inventory.setItem(HEADS_SLOT, headCounter());
        return inventory;
    }

    private void openFirstScreen(Player player) {
        Inventory inventory = newScreen(new RoleScreen(this, null, 0));
        for(Category category : Category.values()) {
            inventory.setItem(category.slot, button(Material.PAPER, Component.text(category.title)));
        }
        player.openInventory(inventory);
    }

    /** A page of a category's roles, sorted: the first 45, then on the second page the next 45. */
    private void openRolePage(Player player, String category, int page) {
        RoleScreen screen = new RoleScreen(this, category, page);
        Inventory inventory = newScreen(screen);
        List<String> sorted = roles.getbyCategorySorted(category);
        for(int slot = 0; slot < ROLES_PER_PAGE && page * ROLES_PER_PAGE + slot < sorted.size(); slot++) {
            String role = sorted.get(page * ROLES_PER_PAGE + slot);
            inventory.setItem(slot, roleButton(role));
            screen.roleSlots.put(slot, role);
        }
        if(page == 0 && sorted.size() > ROLES_PER_PAGE) {
            inventory.setItem(NEXT_PAGE_SLOT, button(Material.NAME_TAG, Component.text("next Page")));
        }
        if(page == 1) {
            inventory.setItem(LAST_PAGE_SLOT, button(Material.NAME_TAG, Component.text("last Page")));
        }
        inventory.setItem(BACK_SLOT, button(Material.MAGMA_CREAM, Component.text("back")));
        player.openInventory(inventory);
    }

    /** A role not chosen is a book; a chosen one is a written book, one per time it was chosen. */
    private ItemStack roleButton(String role) {
        int count = roleCount.getOrDefault(role, 0);
        ItemStack item = button(count == 0 ? Material.BOOK : Material.WRITTEN_BOOK, stored(role));
        item.setAmount(Math.max(1, count));
        return item;
    }

    /** The players left without a role as heads, or a skeleton skull when there are none. */
    private ItemStack headCounter() {
        int heads = heads();
        ItemStack item = button(heads > 0 ? Material.PLAYER_HEAD : Material.SKELETON_SKULL,
                Component.text("Players without roles"));
        item.setAmount(Math.max(1, heads));
        return item;
    }

    /** A screen's button; marked, so one that ever got into an inventory would be taken back. */
    private static ItemStack button(Material type, Component name) {
        ItemStack item = new ItemStack(type);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(name);
        item.setItemMeta(meta);
        return HandedOutItems.mark(item);
    }

    /**
     * A click while one of this game's role screens is open. Every click is cancelled, so no item moves in or out,
     * and only the screen's own slots act: an item of the player's own is no button. Categories and roles answer
     * the clicks 2.6.3 used: a left click opens a category, a left click adds a role and a right click removes one.
     */
    @EventHandler
    public void onRoleScreenClick(InventoryClickEvent event) {
        RoleScreen screen = roleScreenOf(event.getView());
        if(screen == null) {
            return;
        }
        event.setCancelled(true);
        Inventory top = screen.inventory;
        int slot = event.getRawSlot();
        ItemStack current = event.getCurrentItem();
        if(!(event.getWhoClicked() instanceof Player player) || slot < 0 || slot >= top.getSize() || isEmpty(current)) {
            return;
        }
        if(heads() < 0) {
            sendTooManyRoles(player);
        }
        ClickType click = event.getClick();
        String role = screen.roleSlots.get(slot);
        if(screen.category == null) {
            Category category = Category.inSlot(slot);
            if(category != null && click == ClickType.LEFT) {
                openRolePage(player, category.title, 0);
                return;
            }
        } else if(role != null) {
            changeCount(screen, slot, role, click);
            return;
        } else if(slot == BACK_SLOT) {
            openFirstScreen(player);
            return;
        } else if(slot == NEXT_PAGE_SLOT && screen.page == 0) {
            openRolePage(player, screen.category, 1);
            return;
        } else if(slot == LAST_PAGE_SLOT && screen.page == 1) {
            openRolePage(player, screen.category, 0);
            return;
        }
        if(slot == CONFIRM_SLOT) {
            confirm(player);
        }
    }

    /** No drag puts anything into a role screen. */
    @EventHandler
    public void onRoleScreenDrag(InventoryDragEvent event) {
        if(roleScreenOf(event.getView()) != null) {
            event.setCancelled(true);
        }
    }

    /** This game's role screen shown in the view, or null when the view shows something else. */
    private RoleScreen roleScreenOf(InventoryView view) {
        Inventory top = view.getTopInventory();
        if(top != null && top.getHolder() instanceof RoleScreen screen && screen.game == this) {
            return screen;
        }
        return null;
    }

    private void changeCount(RoleScreen screen, int slot, String role, ClickType click) {
        int count = roleCount.getOrDefault(role, 0);
        if(click == ClickType.LEFT) {
            count++;
        } else if(click == ClickType.RIGHT && count > 0) {
            count--;
        } else {
            return;
        }
        roleCount.put(role, count);
        screen.inventory.setItem(slot, roleButton(role));
        screen.inventory.setItem(HEADS_SLOT, headCounter());
    }

    /** Gives the roles out, or refuses when there are more roles than living players; the screen then stays open. */
    private void confirm(Player player) {
        int chosen = rolesChosen();
        int players = alive.size();
        if(!assignRoles()) {
            sendRolesExceedPlayers(player, chosen, players);
            return;
        }
        confirmedFor = new HashSet<>(alive);
        player.closeInventory();
        sendAssignmentConfirmed(player);
    }

    /** Closes this game's role screens, so nothing can be taken out of them once the game is over. */
    private void closeRoleScreens() {
        for(Player player : Bukkit.getOnlinePlayers()) {
            if(roleScreenOf(player.getOpenInventory()) != null) {
                player.closeInventory();
            }
        }
    }

    // ---------------------------------------------------------------- the game's players

    /**
     * With the throwable switch off, an egg, snowball or firework rocket can't be used. The player keeps them: 2.6.3
     * also removed every one of that kind from their inventory (R46, R36).
     */
    @Override
    public void itemInteract(PlayerInteractEvent event){
        Material material = event.getMaterial();
        if((material == Material.EGG || material == Material.SNOWBALL || material == Material.FIREWORK_ROCKET) && !getThrowable()){
            sendYouCantDoThisMessage(event.getPlayer());
            event.setCancelled(true);
        }
    }

    @Override
    public void addPlayer(Player player){
        super.addPlayer(player);
        setUp(player);
    }

    /** What a join does to the player, as 2.6.3's addPlayer; a revive does it again without listing them again. */
    private void setUp(Player player) {
        bar.addPlayer(player);
        forceTeleport(player,getWarp());
        player.setSilent(true);
        scoreboard().addPlayer(player.getName());
        if(!isManager(player.getUniqueId())){
            player.setGameMode(GameMode.ADVENTURE);
            alive.add(player.getUniqueId());
        }
        map.hide(player);
    }

    /** No area and no world limit, as in 2.6.3. */
    @Override
    public void playerMove(PlayerMoveEvent event){
    }

    @Override
    public boolean joinAllowed() {
        return super.joinAllowed() && !started;
    }

    /**
     * A player of the game quits the server and stays in the game. What the game holds for them goes back now, while
     * they are still here: a player who is away when the game ends is never taken out by it.
     */
    @Override
    public void playerLeaveServer(PlayerQuitEvent event) {
        super.playerLeaveServer(event);
        giveBack(event.getPlayer(), true);
    }

    /** A dead player who comes back wears the skull again; a player away at the start gets their books now. */
    @Override
    public void playerJoinServer(PlayerJoinEvent event) {
        super.playerJoinServer(event);
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        if(eliminated.contains(id)) {
            putOnSkull(player);
        }
        if(booksOwed.remove(id)) {
            handOutBooks(player, assignedRole.get(id));
        }
    }

    @Override
    public void end(Player sender){
        if(hasEnded()) return;
        closeRoleScreens();
        super.end(sender);
    }

    /**
     * Leaves the game. What the game holds for the player goes back first, then the snapshot gives them back their
     * game mode, silent flag and effects, and takes back the game's items.
     */
    @Override
    public void removePlayer(OfflinePlayer player){
        UUID id = player.getUniqueId();
        Player online = Bukkit.getPlayer(id);
        if(online != null && isInGame(id)) {
            giveBack(online, false);
        }
        takenHelmet.remove(id);
        takenSlots.remove(id);
        super.removePlayer(player);
        alive.remove(id);
        eliminated.remove(id);
        booksOwed.remove(id);
        if(online != null){
            bar.removePlayer(online);
            map.show(online);
        }
    }

    /**
     * A player who is offline when they're kicked or the game ends is shown on Dynmap again at their next join, as
     * GeoGuessr's players are (R35 g): every player of the game is hidden there. What the game held for them already
     * went back when they quit, so no item is owed.
     */
    @Override
    protected void oweToAbsent(UUID player) {
        MapVisibility shownAgain = map;
        MiniGamesPlugin.getPluginInstance().snapshots().oweBeforeRestore(player, shownAgain::show);
    }

    public Set<String> getRoleNames(){
        return roleCount.keySet();
    }

    public void sendAliveList(CommandSender cs){
        messages().sendInfo(cs, Component.text("Alive players:", NamedTextColor.GREEN));
        messages().sendInfo(cs, Component.text("["+alive.size()+"]: "+names(alive), NamedTextColor.WHITE));
    }

    public void sendEliminatedList(CommandSender cs){
        messages().sendInfo(cs, Component.text("Eliminated players:", NamedTextColor.RED));
        messages().sendInfo(cs, Component.text("["+eliminated.size()+"]: "+names(eliminated), NamedTextColor.WHITE));
    }

    /** The roles by player name, to the game's creator only, as 2.6.3 did. */
    public void sendRoleList(CommandSender cs){
        if(cs instanceof Player player && player.getUniqueId().equals(creator)){
            Map<String,String> byName = new LinkedHashMap<>();
            for(Map.Entry<UUID,String> entry : assignedRole.entrySet()) {
                byName.put(name(entry.getKey()), entry.getValue());
            }
            messages().sendInfo(cs, Component.text("Assigned Roles:", NamedTextColor.WHITE));
            messages().sendInfo(cs, Component.text(String.valueOf(byName), NamedTextColor.WHITE));
        }
    }

    private void sendGivingBooksMessage(CommandSender cs,String role){
        messages().sendInfo(cs, Component.text().append(Component.text("The game has begun! Your role is "))
                .append(Component.text().color(NamedTextColor.WHITE).append(stored(String.valueOf(role))))
                .append(Component.text(". Check your inventory for a book stating your role. Do not tell anyone "
                        + "your role unless the host tells you otherwise")).build());
    }

    private void sendGameStartMessage(){
        for(Player p: getOnlinePlayers()){
            messages().sendInfo(p,"The game was started.");
        }
    }

    private void sendAlreadyVotedMessage(CommandSender cs){
        messages().sendError(cs,"You already voted on this one.");
    }

    private void sendVoteManager(CommandSender cs){
        messages().sendError(cs,"You can´t suggest the manager.");
    }

    private void sendAlreadyEliminatedMessage(CommandSender cs){
        messages().sendError(cs,"This player was already eliminated.");
    }

    private void sendYouCantDoThisMessage(CommandSender cs){
        messages().sendError(cs,"You can´t do this right now.");
    }

    private void sendVoteMessage(boolean bool,Player player){
        String text = player.getName()+(bool ? " voted yay." : " voted nay.");
        for(Player p: getOnlinePlayers()){
            messages().sendInfo(p,text);
        }
    }

    private void sendPutUpForVoteMessage(Player player){
        for(Player p: getOnlinePlayers()){
            messages().sendInfo(p,player.getName()+" was put up for voting. You can vote yay to see "+player.getName()+" dead, or nay to pardon them.");
        }
    }

    private void sendTooManyRoles(CommandSender cs){
        messages().sendError(cs,"You chose to many roles. Please reduce them!");
    }

    /** Fix 1.18: the confirm refuses more roles than living players. */
    private void sendRolesExceedPlayers(CommandSender cs, int roles, int players){
        messages().sendError(cs,"No role was given: there are "+count(roles,"role")+" for "+count(players,"player")
                +" still alive. Remove "+count(roles-players,"role")+" and confirm again.");
    }

    /** Spec 1.18: {@code /game start} before any confirm. */
    private void sendNoRolesYet(CommandSender cs){
        messages().sendError(cs,"No roles were given yet. Choose them with /game config and confirm, then type /game start.");
    }

    /** Spec 1.18: {@code /game start} after the living players changed since the confirm. */
    private void sendLivingChanged(CommandSender cs){
        messages().sendError(cs,"The living players changed since the roles were given. Confirm the roles again with "
                +"/game config, then type /game start.");
    }

    private static String count(int n, String noun) {
        return n+" "+noun+(n == 1 ? "" : "s");
    }

    private void sendSuggestionMessage(Player player,CommandSender cs){
        for(Player p: getOnlinePlayers()){
            messages().sendInfo(p,player.getName()+ " was suggested by "+cs.getName());
        }
    }

    private void sendVoteYourselfMessage(CommandSender cs){
        messages().sendError(cs,"You can´t for for yourself.");
    }

    private void sendYouAreDead(CommandSender cs){
        messages().sendError(cs,"You are dead.");
    }

    private void sendPlayerPardoned(String player){
        for(Player p: getOnlinePlayers()){
            messages().sendInfo(p,player+" was pardoned.");
        }
    }

    private void sendPlayerEliminated(Player player){
        for(Player p:getOnlinePlayers()){
            messages().sendInfo(p,player.getName()+" was eliminated from the game.");
        }
    }

    private void sendPlayerRevived(CommandSender cs,Player player){
        messages().sendInfo(cs,"You revived "+player.getName()+".");
    }

    private void sendAssignmentConfirmed(CommandSender cs){
        messages().sendInfo(cs,"The players were assigned a role. Type /game start to start the game and give them their role-book.");
    }
}
