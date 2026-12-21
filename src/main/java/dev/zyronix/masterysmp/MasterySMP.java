package dev.zyronix.masterysmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Team;
import org.bukkit.util.Vector;

import java.io.File;
import java.time.Duration;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class MasterySMP extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {
    enum Mastery {
        SWORD("Sword", "§b", "Combo Flow", "Rift Slash", "Eclipse", Material.IRON_SWORD),
        AXE("Axe", "§6", "Heavy Momentum", "Quake", "Cataclysm", Material.IRON_AXE),
        BOW("Bow", "§d", "Far Sight", "Phantom Volley", "Starfall", Material.BOW),
        SHIELD("Shield", "§a", "Fortify", "Aegis Pulse", "Bastion", Material.SHIELD),
        SURVIVAL("Survival", "§2", "Adaptation", "Second Wind", "Wildheart", Material.GOLDEN_APPLE);
        final String label, color, passive, active, ultimate; final Material icon;
        Mastery(String label,String color,String passive,String active,String ultimate,Material icon){this.label=label;this.color=color;this.passive=passive;this.active=active;this.ultimate=ultimate;this.icon=icon;}
        static Mastery parse(String s){try{return valueOf(s.toUpperCase(Locale.ROOT));}catch(Exception e){return null;}}
    }
    static final class Profile {
        Mastery mastery; int level=1; long xp=0; double charge=0; long activeReady=0, ultimateReady=0; int combo=0; long lastHit=0;
    }
    private static final class MasteryMenuHolder implements InventoryHolder {
        private Inventory inventory;
        void setInventory(Inventory inventory){this.inventory=inventory;}
        @Override public Inventory getInventory(){return inventory;}
    }
    private final Map<UUID,Profile> profiles=new HashMap<>();
    private final Map<UUID,BukkitTask> visualTasks=new HashMap<>();
    private final Map<UUID,UUID> projectileOwners=new HashMap<>();
    private final Map<UUID,Long> movementVisualReady=new HashMap<>();
    private final Set<UUID> hudPlayers=new HashSet<>();
    private final Set<UUID> packLoaded=new HashSet<>();
    private final Map<UUID,BukkitTask> packCheckTasks=new HashMap<>();
    private File dataFile; private YamlConfiguration data; private MasteryVisualEffectManager visuals;
    private NamespacedKey masteryKey;
    private BukkitTask autosaveTask, hudTask;

    @Override public void onEnable(){
        saveDefaultConfig();
        masteryKey=new NamespacedKey(this,"mastery"); visuals=new MasteryVisualEffectManager(this);
        loadProfiles(); Bukkit.getPluginManager().registerEvents(this,this);
        Objects.requireNonNull(getCommand("mastery")).setExecutor(this); Objects.requireNonNull(getCommand("mastery")).setTabCompleter(this);
        scheduleTasks();
        for(Player p:Bukkit.getOnlinePlayers()){ensureProfile(p);startPackStatusCheck(p);}
        getLogger().info("Mastery SMP enabled: five mastery paths loaded.");
    }
    private void scheduleTasks(){
        if(autosaveTask!=null)autosaveTask.cancel();
        if(hudTask!=null)hudTask.cancel();
        long autosaveSeconds=Math.max(1,Math.min(86400,getConfig().getLong("settings.autosave-seconds",60)));
        long autosaveTicks=autosaveSeconds*20L;
        autosaveTask=Bukkit.getScheduler().runTaskTimer(this,this::saveProfiles,autosaveTicks,autosaveTicks);
        long hudTicks=Math.max(5,Math.min(1200,getConfig().getLong("settings.hud-update-ticks",10)));
        hudTask=Bukkit.getScheduler().runTaskTimer(this,this::updateHud,hudTicks,hudTicks);
    }
    @Override public void onDisable(){
        if(autosaveTask!=null)autosaveTask.cancel();
        if(hudTask!=null)hudTask.cancel();
        for(UUID id:hudPlayers){Player player=Bukkit.getPlayer(id);if(player!=null)player.sendActionBar(Component.empty());}hudPlayers.clear();packLoaded.clear();
        for(BukkitTask task:packCheckTasks.values())task.cancel();packCheckTasks.clear();
        for(BukkitTask task:visualTasks.values())task.cancel();visualTasks.clear();saveProfiles();
    }
    private void loadProfiles(){
        dataFile=new File(getDataFolder(),"players.yml"); if(!getDataFolder().exists())getDataFolder().mkdirs();
        data=YamlConfiguration.loadConfiguration(dataFile);
        for(String id:data.getKeys(false)){try{UUID uuid=UUID.fromString(id);Profile p=new Profile();p.mastery=Mastery.parse(data.getString(id+".mastery",""));p.level=Math.max(1,Math.min(10000,data.getInt(id+".level",1)));p.xp=Math.max(0,data.getLong(id+".xp",0));p.charge=finiteClamp(data.getDouble(id+".charge",0),0,100,0);p.activeReady=Math.max(0,data.getLong(id+".active-ready",0));p.ultimateReady=Math.max(0,data.getLong(id+".ultimate-ready",0));if(p.mastery!=null)profiles.put(uuid,p);}catch(Exception ignored){}}
    }
    private void saveProfiles(){
        if(data==null)return;
        for(var entry:profiles.entrySet()){String k=entry.getKey().toString();Profile p=entry.getValue();data.set(k+".mastery",p.mastery==null?null:p.mastery.name());data.set(k+".level",p.level);data.set(k+".xp",p.xp);data.set(k+".charge",p.charge);data.set(k+".active-ready",p.activeReady);data.set(k+".ultimate-ready",p.ultimateReady);}
        try{data.save(dataFile);}catch(IOException e){getLogger().severe("Could not save player data: "+e.getMessage());}
    }
    private static double finiteClamp(double value,double min,double max,double fallback){return Double.isFinite(value)?Math.max(min,Math.min(max,value)):fallback;}
    private Profile profile(Player p){return profiles.computeIfAbsent(p.getUniqueId(),id->new Profile());}
    private void ensureProfile(Player p){
        Profile pr=profile(p);if(pr.mastery==null&&getConfig().getBoolean("settings.assign-on-first-join",true)){Mastery[] all=Mastery.values();pr.mastery=all[ThreadLocalRandom.current().nextInt(all.length)];p.getPersistentDataContainer().set(masteryKey,PersistentDataType.STRING,pr.mastery.name());p.sendMessage("§8§lMASTERY §7» "+pr.mastery.color+"Your path has awakened: §l"+pr.mastery.label+"§r"+pr.mastery.color+"!");visuals.activation(p);}
    }
    @EventHandler public void onJoin(PlayerJoinEvent e){ensureProfile(e.getPlayer());startPackStatusCheck(e.getPlayer());}
    private void startPackStatusCheck(Player player){
        UUID id=player.getUniqueId();BukkitTask previous=packCheckTasks.remove(id);if(previous!=null)previous.cancel();
        int[] elapsed={0};
        BukkitTask task=Bukkit.getScheduler().runTaskTimer(this,()->{
            elapsed[0]+=20;
            if(!player.isOnline()||elapsed[0]>=1200||player.hasResourcePack()){
                if(player.isOnline()&&player.hasResourcePack())packLoaded.add(id);
                BukkitTask current=packCheckTasks.remove(id);if(current!=null)current.cancel();
                if(player.isOnline())refreshProfileMenu(player);
            }
        },20,20);
        packCheckTasks.put(id,task);
    }
    @EventHandler public void onResourcePackStatus(PlayerResourcePackStatusEvent e){
        PlayerResourcePackStatusEvent.Status status=e.getStatus();UUID id=e.getPlayer().getUniqueId();
        if(status==PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED){packLoaded.add(id);BukkitTask task=packCheckTasks.remove(id);if(task!=null)task.cancel();refreshProfileMenu(e.getPlayer());}
        else if(status==PlayerResourcePackStatusEvent.Status.DECLINED||status==PlayerResourcePackStatusEvent.Status.DISCARDED||status==PlayerResourcePackStatusEvent.Status.FAILED_DOWNLOAD||status==PlayerResourcePackStatusEvent.Status.FAILED_RELOAD||status==PlayerResourcePackStatusEvent.Status.INVALID_URL){packLoaded.remove(id);BukkitTask task=packCheckTasks.remove(id);if(task!=null)task.cancel();refreshProfileMenu(e.getPlayer());}
    }
    private void refreshProfileMenu(Player player){if(player.getOpenInventory().getTopInventory().getHolder() instanceof MasteryMenuHolder)openMenu(player);}
    @EventHandler public void onQuit(PlayerQuitEvent e){BukkitTask t=visualTasks.remove(e.getPlayer().getUniqueId());if(t!=null)t.cancel();movementVisualReady.remove(e.getPlayer().getUniqueId());hudPlayers.remove(e.getPlayer().getUniqueId());packLoaded.remove(e.getPlayer().getUniqueId());BukkitTask packCheck=packCheckTasks.remove(e.getPlayer().getUniqueId());if(packCheck!=null)packCheck.cancel();for(UUID projectile:new ArrayList<>(projectileOwners.keySet()))if(e.getPlayer().getUniqueId().equals(projectileOwners.get(projectile))){BukkitTask task=visualTasks.remove(projectile);if(task!=null)task.cancel();projectileOwners.remove(projectile);}saveProfiles();}
    @EventHandler public void onMobDeath(EntityDeathEvent e){
        // PlayerDeathEvent extends EntityDeathEvent; passive mobs must not grant hostile-kill XP.
        if(!(e.getEntity() instanceof Enemy))return;
        Player killer=e.getEntity().getKiller();
        if(killer!=null){ensureProfile(killer);gainXp(killer,getConfig().getInt("settings.xp-per-hostile-kill",8));}
    }
    @EventHandler public void onDeath(PlayerDeathEvent e){
        Player killer=e.getEntity().getKiller();if(killer!=null&&killer!=e.getEntity()){addCharge(killer,getConfig().getDouble("settings.ultimate-charge-per-kill",25));gainXp(killer,getConfig().getInt("settings.xp-per-player-kill",35));visuals.effect(killer,MasteryVisualEffectManager.EventType.KILL,killer.getLocation());}
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void onDamage(EntityDamageByEntityEvent e){
        if(e.isCancelled())return;
        Player attacker=resolvePlayer(e.getDamager()); Player defender=e.getEntity() instanceof Player p?p:null;
        if(attacker!=null&&attacker!=defender){
            Profile a=profile(attacker);ensureProfile(attacker);
            if(a.mastery!=null){
                visuals.effect(attacker,MasteryVisualEffectManager.EventType.ATTACK,e.getEntity().getLocation());
                addCharge(attacker,getConfig().getDouble("settings.ultimate-charge-per-hit",8));
                long now=System.currentTimeMillis();
                if(a.mastery==Mastery.SWORD){a.combo=now-a.lastHit<1800?a.combo+1:1;a.lastHit=now;if(a.combo>=3){e.setDamage(e.getDamage()+0.8);visuals.combo(attacker,e.getEntity().getLocation().add(0,1,0));}}
                if(a.mastery==Mastery.AXE&&e.getDamager() instanceof Player){e.setDamage(e.getDamage()+0.35);}
                if(a.mastery==Mastery.BOW&&e.getDamager() instanceof Projectile){e.setDamage(e.getDamage()+0.75);}
                if(defender!=null){gainXp(attacker,1);if(a.mastery==Mastery.BOW&&getConfig().getBoolean("sounds.enabled",true))attacker.playSound(attacker.getLocation(),"entity.arrow.hit_player",.35f,1.5f);}
            }
        }
        if(defender!=null){
            ensureProfile(defender);Profile d=profile(defender);
            if(d.mastery!=null){
                if(d.mastery==Mastery.SHIELD&&defender.isBlocking()){double reduction=finiteClamp(getConfig().getDouble("abilities.shield.reduction",.35),0,1,.35);e.setDamage(e.getDamage()*(1.0-reduction));visuals.effect(defender,MasteryVisualEffectManager.EventType.BLOCK,defender.getLocation());if(attacker!=null){Vector push=attacker.getLocation().toVector().subtract(defender.getLocation().toVector()).normalize().multiply(.35);attacker.setVelocity(attacker.getVelocity().add(push));}}
                else visuals.effect(defender,MasteryVisualEffectManager.EventType.HURT,defender.getLocation());
                if(d.mastery==Mastery.SURVIVAL&&defender.getHealth()<defender.getAttribute(Attribute.MAX_HEALTH).getValue()*.35)e.setDamage(e.getDamage()*.92);
            }
        }
    }
    private Player resolvePlayer(Entity entity){if(entity instanceof Player p)return p;if(entity instanceof Projectile projectile&&projectile.getShooter() instanceof Player p)return p;return null;}
    private Vector horizontalDirection(Player player){
        Vector direction=player.getLocation().getDirection().setY(0);
        if(direction.lengthSquared()<1.0E-8){double yaw=Math.toRadians(player.getLocation().getYaw());direction=new Vector(-Math.sin(yaw),0,Math.cos(yaw));}
        return direction.normalize();
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void onProjectileLaunch(ProjectileLaunchEvent e){
        Projectile projectile=e.getEntity();
        if(projectile.getShooter() instanceof Player p){ensureProfile(p);if(profile(p).mastery==Mastery.BOW){UUID id=projectile.getUniqueId();BukkitTask task=Bukkit.getScheduler().runTaskTimer(this,()->{if(!projectile.isValid()){BukkitTask t=visualTasks.remove(id);projectileOwners.remove(id);if(t!=null)t.cancel();return;}visuals.projectileTrail(p,projectile.getLocation());},1,2);visualTasks.put(id,task);projectileOwners.put(id,p.getUniqueId());}}
    }
    @EventHandler public void onProjectileHit(ProjectileHitEvent e){
        if(e.getEntity().getShooter() instanceof Player p){
            BukkitTask t=visualTasks.remove(e.getEntity().getUniqueId());projectileOwners.remove(e.getEntity().getUniqueId());if(t!=null)t.cancel();
            if(profile(p).mastery==Mastery.BOW)visuals.effect(p,MasteryVisualEffectManager.EventType.PROJECTILE_IMPACT,e.getEntity().getLocation());
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void onInteract(PlayerInteractEvent e){
        // PlayerInteractEvent may fire for both hands; only activate once per click.
        if(e.getHand()!=EquipmentSlot.HAND)return;
        if(!e.getPlayer().isSneaking())return;
        if(e.getAction()!=Action.RIGHT_CLICK_AIR&&e.getAction()!=Action.RIGHT_CLICK_BLOCK)return;
        if(e.getPlayer().hasPermission("masterysmp.use")&&activate(e.getPlayer(),false))e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void onMove(PlayerMoveEvent e){
        // A teleport can change worlds; Location#distanceSquared rejects cross-world pairs.
        Location to=e.getTo();
        if(to==null||e.getFrom().getWorld()!=to.getWorld())return;
        Player player=e.getPlayer();Profile p=profile(player);long now=System.currentTimeMillis();
        if(p.mastery==Mastery.SURVIVAL&&player.isSprinting()&&e.getFrom().distanceSquared(to)>.05&&now>=movementVisualReady.getOrDefault(player.getUniqueId(),0L)){
            movementVisualReady.put(player.getUniqueId(),now+250L);
            visuals.effect(player,MasteryVisualEffectManager.EventType.MOVEMENT,player.getLocation());
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void onInventory(InventoryClickEvent e){if(e.isCancelled())return;if(!(e.getWhoClicked() instanceof Player p))return;if(!(e.getView().getTopInventory().getHolder() instanceof MasteryMenuHolder))return;e.setCancelled(true);if(e.getRawSlot()==22){p.closeInventory();activate(p,false);}if(e.getRawSlot()==24){p.closeInventory();activate(p,true);}}
    @EventHandler public void onInventoryDrag(InventoryDragEvent e){
        if(e.getView().getTopInventory().getHolder() instanceof MasteryMenuHolder)e.setCancelled(true);
    }
    private boolean activate(Player p,boolean ultimate){
        if(!p.hasPermission("masterysmp.use")&&!p.hasPermission("masterysmp.admin")){p.sendMessage("§cNo permission.");return false;}
        ensureProfile(p);Profile pr=profile(p);if(pr.mastery==null)return false;
        long now=System.currentTimeMillis();long ready=ultimate?pr.ultimateReady:pr.activeReady;
        if(now<ready){p.sendMessage("§cReady in "+((ready-now+999)/1000)+"s.");return false;}
        double requiredCharge=finiteClamp(getConfig().getDouble("abilities.ultimate.charge",100),1,100,100);if(ultimate&&pr.charge<requiredCharge){p.sendMessage("§cYour ultimate needs more charge.");return false;}
        if(ultimate){pr.charge=0;pr.ultimateReady=now+Math.max(0,Math.min(604800,getConfig().getLong("abilities.ultimate.cooldown",90)))*1000L;}else pr.activeReady=now+Math.max(0,Math.min(604800,getConfig().getLong("abilities.active.cooldown",18)))*1000L;
        runAbility(p,pr.mastery,ultimate);gainXp(p,getConfig().getInt("settings.xp-per-ability-use",3));return true;
    }
    private void runAbility(Player p,Mastery m,boolean ult){
        Location origin=p.getLocation();double range=finiteClamp(getConfig().getDouble("abilities.combat.range",7),0,64,7);double damage=finiteClamp(getConfig().getDouble("abilities.combat.damage",3),0,100,3);
        visuals.effect(p,ult?MasteryVisualEffectManager.EventType.ULTIMATE:MasteryVisualEffectManager.EventType.ACTIVE,origin);
        p.sendMessage("§8§lMASTERY §7» "+m.color+(ult?m.ultimate:m.active)+" §factivated!");
        switch(m){
            case SWORD -> {if(!ult){Vector dir=horizontalDirection(p);Set<UUID> hit=new HashSet<>();for(int i=1;i<=5;i++){Location point=origin.clone().add(dir.clone().multiply(i));for(Entity ent:p.getWorld().getNearbyEntities(point,1.5,1.5,1.5))if(ent instanceof LivingEntity l&&l!=p&&hit.add(l.getUniqueId()))l.damage(damage,p);}}else{for(Entity ent:p.getNearbyEntities(range,3,range))if(ent instanceof LivingEntity l&&l!=p){l.damage(damage+2,p);l.setVelocity(l.getVelocity().add(new Vector(0,.25,0)));}}}
            case AXE -> {double r=ult?range+2:range;for(Entity ent:p.getNearbyEntities(r,3,r))if(ent instanceof LivingEntity l&&l!=p){l.damage(damage+(ult?3:1),p);Vector knock=l.getLocation().toVector().subtract(origin.toVector()).setY(0);if(knock.lengthSquared()<1.0E-8)knock=horizontalDirection(p);knock.normalize().multiply(ult?1.15:.65);knock.setY(.28);l.setVelocity(l.getVelocity().add(knock));}}
            case BOW -> {if(!ult){for(int i=-1;i<=1;i++){Arrow a=p.launchProjectile(Arrow.class);Vector v=p.getEyeLocation().getDirection().clone().rotateAroundY(i*.12).normalize().multiply(2.4);a.setVelocity(v);a.setDamage(2.5);a.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);}}else{for(int i=0;i<5;i++){Arrow a=p.launchProjectile(Arrow.class);a.setVelocity(p.getEyeLocation().getDirection().clone().rotateAroundY((i-2)*.18).multiply(2.7));a.setDamage(3.5);a.setFireTicks(20);a.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);}}}
            case SHIELD -> {int ticks=(int)(Math.max(1,Math.min(1_000_000,getConfig().getLong(ult?"abilities.ultimate.duration":"abilities.active.duration",5)))*20L);p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE,ticks,ult?2:1));p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION,ticks,ult?2:0));Team team=Bukkit.getScoreboardManager().getMainScoreboard().getEntryTeam(p.getName());if(team!=null)for(Entity ent:p.getNearbyEntities(ult?range:3,3,ult?range:3))if(ent instanceof Player ally&&ally!=p&&team.hasEntry(ally.getName()))ally.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE,ticks,0));}
            case SURVIVAL -> {double maxHealth=p.getAttribute(Attribute.MAX_HEALTH)==null?20.0:p.getAttribute(Attribute.MAX_HEALTH).getValue();double heal=ult?8:finiteClamp(getConfig().getDouble("abilities.survival.heal",4),0,maxHealth,4);p.setHealth(Math.min(maxHealth,p.getHealth()+heal));int ticks=(int)(Math.max(1,Math.min(1_000_000,getConfig().getLong(ult?"abilities.ultimate.duration":"abilities.active.duration",5)))*20L);p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION,ticks,ult?2:1));p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED,ticks,ult?1:0));p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE,ticks,0));}
        }
        if(ult)p.showTitle(Title.title(LegacyComponentSerializer.legacySection().deserialize("§d✦ ULTIMATE"),LegacyComponentSerializer.legacySection().deserialize("§f"+m.ultimate),Title.Times.times(Duration.ofMillis(250),Duration.ofMillis(1750),Duration.ofMillis(500))));
    }
    private void damageNearby(Player owner,Location center,double radius,double damage){for(Entity ent:owner.getWorld().getNearbyEntities(center,radius,radius,radius))if(ent instanceof LivingEntity l&&l!=owner)l.damage(damage,owner);}
    private void addCharge(Player p,double amount){Profile pr=profile(p);double safeAmount=finiteClamp(amount,0,100,0);pr.charge=finiteClamp(pr.charge+safeAmount,0,100,0);}
    private void gainXp(Player p,int amount){if(amount<=0)return;Profile pr=profile(p);if(pr.mastery==null)return;pr.xp=pr.xp>Long.MAX_VALUE-amount?Long.MAX_VALUE:pr.xp+amount;int maxLevel=Math.max(1,Math.min(10000,getConfig().getInt("progression.max-level",50)));while(pr.level<maxLevel){long required=xpRequired(pr.level);if(pr.xp<required)break;pr.xp-=required;pr.level++;p.sendMessage("§d✦ Mastery level increased to §f"+pr.level+"§d!");if(getConfig().getBoolean("sounds.enabled",true))p.playSound(p.getLocation(),"entity.player.levelup",.6f,1.4f);}}
    private long xpRequired(int level){long base=Math.max(1,Math.min(1_000_000_000L,getConfig().getLong("progression.base-xp",100)));long step=Math.max(0,Math.min(1_000_000_000L,getConfig().getLong("progression.xp-per-level",75)));long extra=(long)Math.max(0,level-1)*step;return base>Long.MAX_VALUE-extra?Long.MAX_VALUE:base+extra;}
    private void updateHud(){
        if(!getConfig().getBoolean("hud.enabled",true)){for(UUID id:new HashSet<>(hudPlayers)){Player player=Bukkit.getPlayer(id);if(player!=null)player.sendActionBar(Component.empty());}hudPlayers.clear();return;}
        for(Player p:Bukkit.getOnlinePlayers()){
            Profile pr=profile(p);
            if(pr.mastery==null){if(hudPlayers.remove(p.getUniqueId()))p.sendActionBar(Component.empty());continue;}
            long remain=Math.max(0,(pr.activeReady-System.currentTimeMillis()+999)/1000);
            // Keep the HUD entirely vanilla-font compatible. A client without the
            // optional pack must never receive a custom-font glyph or missing model.
            String cooldown=getConfig().getBoolean("hud.show-cooldown",true)?(remain>0?" §c"+remain+"s":" §aREADY"):"";
            String bar="§8✦ "+pr.mastery.color+pr.mastery.label+" §7Lv."+pr.level+
                    " §8│ §b"+pr.mastery.active+cooldown+
                    " §8│ §dULT "+(int)pr.charge+"%"+(pr.charge>=100?" §d✦":"");
            Component hud;
            if(packLoaded.contains(p.getUniqueId())){
                int glyphCode=switch(pr.mastery){case SWORD->0xE000;case AXE->0xE001;case BOW->0xE002;case SHIELD->0xE003;case SURVIVAL->0xE004;};
                hud=Component.text(String.valueOf((char)glyphCode)).font(Key.key("mastery","mastery"))
                        .append(Component.text(" "))
                        .append(LegacyComponentSerializer.legacySection().deserialize(bar));
            }else hud=LegacyComponentSerializer.legacySection().deserialize("["+pr.mastery.label.toUpperCase(Locale.ROOT)+"] "+bar);
            p.sendActionBar(hud);hudPlayers.add(p.getUniqueId());
        }
    }
    private void openMenu(Player p){
        ensureProfile(p);Profile pr=profile(p);MasteryMenuHolder holder=new MasteryMenuHolder();Inventory inv=Bukkit.createInventory(holder,45,LegacyComponentSerializer.legacySection().deserialize("§0✦ MASTERY PROFILE"));holder.setInventory(inv);
        ItemStack filler=item(Material.BLACK_STAINED_GLASS_PANE," ");for(int i=0;i<45;i++)inv.setItem(i,filler);
        if(pr.mastery!=null){Mastery m=pr.mastery;inv.setItem(13,modelItem(p,m.icon,m.name().toLowerCase(Locale.ROOT)+"_token",m.color+"§l"+m.label+" MASTERY","§7Your assigned path.","§7Level: §f"+pr.level,"§7XP: §f"+pr.xp+" / "+xpRequired(pr.level),"§7Ultimate: §d"+(int)pr.charge+"%"));inv.setItem(20,modelItem(p,Material.ENCHANTED_BOOK,m.name().toLowerCase(Locale.ROOT)+"_passive","§bPassive: §f"+m.passive,"§7Always active; mastery-owned."));inv.setItem(22,modelItem(p,Material.NETHER_STAR,m.name().toLowerCase(Locale.ROOT)+"_active","§dActive: §f"+m.active,"§7Click to activate"));inv.setItem(24,modelItem(p,Material.NETHER_STAR,m.name().toLowerCase(Locale.ROOT)+"_ultimate","§5Ultimate: §f"+m.ultimate,"§7Use /mastery ultimate when fully charged"));inv.setItem(31,item(Material.EXPERIENCE_BOTTLE,"§aProgression","§7Earn XP through combat and abilities."));}
        p.openInventory(inv);
    }
    private ItemStack modelItem(Player player,Material mat,String model,String name,String... lore){
        ItemStack stack=item(mat,name,lore);
        // Only use custom item definitions after this client confirms the pack loaded.
        // Everyone else keeps the vanilla icon, avoiding purple/black missing-model textures.
        if(packLoaded.contains(player.getUniqueId())){
            ItemMeta meta=stack.getItemMeta();
            meta.setItemModel(new NamespacedKey("mastery",model));
            stack.setItemMeta(meta);
        }
        return stack;
    }
    private ItemStack item(Material mat,String name,String... lore){ItemStack stack=new ItemStack(mat);ItemMeta meta=stack.getItemMeta();meta.displayName(LegacyComponentSerializer.legacySection().deserialize(name));List<Component> lines=new ArrayList<>();for(String s:lore)lines.add(LegacyComponentSerializer.legacySection().deserialize(s));meta.lore(lines);stack.setItemMeta(meta);return stack;}
    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){
        if(!(sender instanceof Player p)){if(args.length>=2&&args[0].equalsIgnoreCase("admin"))return admin(sender,args);sender.sendMessage("Player only.");return true;}
        if(!p.hasPermission("masterysmp.use")&&!p.hasPermission("masterysmp.admin")){p.sendMessage("§cNo permission.");return true;}
        if(args.length==0){openMenu(p);return true;}
        switch(args[0].toLowerCase(Locale.ROOT)){
            case "info" -> {ensureProfile(p);Profile pr=profile(p);p.sendMessage(pr.mastery==null?"§cNo mastery assigned.":"§8§lMASTERY §7» "+pr.mastery.color+pr.mastery.label+" §7| Level "+pr.level+" | "+pr.mastery.passive+" / "+pr.mastery.active+" / "+pr.mastery.ultimate);}
            case "stats" -> {Profile pr=profile(p);p.sendMessage("§dLevel §f"+pr.level+" §7• XP §f"+pr.xp+" §7• Ultimate §f"+(int)pr.charge+"%");}
            case "ability" -> activate(p,false);
            case "ultimate" -> activate(p,true);
            case "admin" -> {if(!p.hasPermission("masterysmp.admin")){p.sendMessage("§cNo permission.");return true;}return admin(sender,args);}
            default -> openMenu(p);
        }return true;
    }
    private boolean admin(CommandSender sender,String[] args){
        if(!sender.hasPermission("masterysmp.admin")){sender.sendMessage("§cNo permission.");return true;}
        if(args.length<2){sender.sendMessage("§c/mastery admin <assign|reset|reload|givexp> ...");return true;}
        switch(args[1].toLowerCase(Locale.ROOT)){
            case "reload" -> {reloadConfig();scheduleTasks();sender.sendMessage("§aMastery SMP configuration reloaded.");}
            case "assign" -> {if(args.length<4){sender.sendMessage("§c/mastery admin assign <player> <mastery>");return true;}Player target=Bukkit.getPlayerExact(args[2]);Mastery m=Mastery.parse(args[3]);if(target==null||m==null){sender.sendMessage("§cPlayer or mastery not found.");return true;}Profile pr=profile(target);pr.mastery=m;pr.charge=0;pr.activeReady=0;pr.ultimateReady=0;pr.combo=0;pr.lastHit=0;target.getPersistentDataContainer().set(masteryKey,PersistentDataType.STRING,m.name());visuals.activation(target);sender.sendMessage("§aAssigned "+m.label+" to "+target.getName());}
            case "reset" -> {if(args.length<3)return true;OfflinePlayer target=Bukkit.getOfflinePlayer(args[2]);profiles.remove(target.getUniqueId());data.set(target.getUniqueId().toString(),null);sender.sendMessage("§aProfile reset. Player receives a new random mastery on next join.");}
            case "givexp" -> {if(args.length<4)return true;Player target=Bukkit.getPlayerExact(args[2]);try{int amount=Integer.parseInt(args[3]);if(target==null||amount<1||amount>1000000)throw new IllegalArgumentException();gainXp(target,amount);sender.sendMessage("§aGranted "+amount+" mastery XP.");}catch(Exception ex){sender.sendMessage("§cInvalid player or XP amount.");}}
            default -> sender.sendMessage("§cUnknown admin subcommand.");
        }saveProfiles();return true;
    }
    @Override public List<String> onTabComplete(CommandSender s,Command c,String a,String[] args){
        if(args.length==1)return List.of("info","stats","ability","ultimate","admin").stream().filter(x->x.startsWith(args[0].toLowerCase())).toList();
        if(args.length==2&&args[0].equalsIgnoreCase("admin"))return List.of("assign","reset","reload","givexp");
        if(args.length==3&&args[0].equalsIgnoreCase("admin")&&args[1].equalsIgnoreCase("assign"))return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
        if(args.length==4&&args[0].equalsIgnoreCase("admin")&&args[1].equalsIgnoreCase("assign"))return Arrays.stream(Mastery.values()).map(m->m.name().toLowerCase()).toList();
        return Collections.emptyList();
    }

    final class MasteryVisualEffectManager {
        enum EventType { ATTACK,HURT,BLOCK,KILL,ACTIVE,ULTIMATE,PROJECTILE_IMPACT,MOVEMENT }
        private final MasterySMP plugin;
        MasteryVisualEffectManager(MasterySMP plugin){this.plugin=plugin;}
        private boolean enabled(){return plugin.getConfig().getBoolean("particles.enabled",true);}
        private int count(int base){double density=finiteClamp(plugin.getConfig().getDouble("particles.density",1),.1,2,1);return Math.max(1,Math.min(128,(int)Math.round(Math.max(1,base)*density)));}
        private void dust(Player p,Location l,Color color,int amount){if(enabled())p.getWorld().spawnParticle(Particle.DUST,l,count(amount),.22,.25,.22,.01,new Particle.DustOptions(color,1.25f));}
        void effect(Player owner,EventType type,Location at){
            Profile pr=profile(owner);Mastery m=pr.mastery;if(m==null)return;
            Location center=at.clone().add(0,.9,0);World w=at.getWorld();Color c=switch(m){case SWORD->Color.fromRGB(65,205,255);case AXE->Color.fromRGB(255,137,55);case BOW->Color.fromRGB(177,105,255);case SHIELD->Color.fromRGB(70,235,170);case SURVIVAL->Color.fromRGB(155,220,90);};
            if(enabled())switch(m){
                case SWORD -> {if(type==EventType.ATTACK||type==EventType.PROJECTILE_IMPACT||type==EventType.ACTIVE){w.spawnParticle(Particle.SWEEP_ATTACK,center,1,0,0,0,0);arc(owner,center,c);}else if(type==EventType.ULTIMATE){w.spawnParticle(Particle.SONIC_BOOM,center,1,0,0,0,0);ring(owner,center,c,2.8);}else dust(owner,center,c,7);}
                case AXE -> {if(type==EventType.ATTACK||type==EventType.ACTIVE||type==EventType.ULTIMATE){w.spawnParticle(Particle.CLOUD,at, count(type==EventType.ULTIMATE?24:12),.7,.08,.7,.12);w.spawnParticle(Particle.CRIT,center,count(8),.3,.3,.3,.15);ring(owner,at,c,type==EventType.ULTIMATE?4:1.7);if(type==EventType.ULTIMATE)w.spawnParticle(Particle.SONIC_BOOM,center,1,0,0,0,0);}else dust(owner,center,c,8);}
                case BOW -> {if(type==EventType.PROJECTILE_IMPACT||type==EventType.ATTACK){w.spawnParticle(Particle.CRIT,center,count(9),.2,.2,.2,.1);w.spawnParticle(Particle.ELECTRIC_SPARK,center,count(6),.25,.25,.25,.05);}else if(type==EventType.ULTIMATE)w.spawnParticle(Particle.SONIC_BOOM,center,1,0,0,0,0);else w.spawnParticle(Particle.ENCHANT,center,count(8),.3,.3,.3,.6);}
                case SHIELD -> {if(type==EventType.BLOCK||type==EventType.HURT){w.spawnParticle(Particle.WAX_ON,center,count(8),.35,.35,.35,.05);w.spawnParticle(Particle.ELECTRIC_SPARK,center,count(8),.3,.3,.3,.04);ring(owner,center,c,1.1);}else if(type==EventType.ULTIMATE){w.spawnParticle(Particle.TOTEM_OF_UNDYING,center,count(22),.6,.8,.6,.3);ring(owner,center,c,3.2);}else if(type==EventType.ACTIVE){w.spawnParticle(Particle.TOTEM_OF_UNDYING,center,count(14),.45,.6,.45,.12);ring(owner,center,c,2.0);}else w.spawnParticle(Particle.GLOW,center,count(5),.3,.4,.3,.01);}
                case SURVIVAL -> {if(type==EventType.ACTIVE||type==EventType.ULTIMATE){w.spawnParticle(Particle.HEART,center,count(ultCount(type)),.5,.5,.5,.1);w.spawnParticle(Particle.HAPPY_VILLAGER,center,count(12),.5,.5,.5,.1);ring(owner,center,c,1.5);}else if(type==EventType.MOVEMENT)w.spawnParticle(Particle.SOUL_FIRE_FLAME,at,count(3),.18,.08,.18,.01);else{w.spawnParticle(Particle.GLOW,center,count(5),.3,.4,.3,.01);dust(owner,center,c,4);}}
            }
            if(plugin.getConfig().getBoolean("sounds.enabled",true)&&(type==EventType.ACTIVE||type==EventType.ULTIMATE||type==EventType.BLOCK)){String sound=switch(m){case SWORD->"entity.player.attack.sweep";case AXE->"entity.generic.explode";case BOW->"entity.arrow.shoot";case SHIELD->"item.shield.block";case SURVIVAL->"block.amethyst_block.chime";};owner.getWorld().playSound(at,sound,.45f,type==EventType.ULTIMATE?1.35f:1f);}
        }
        private int ultCount(EventType type){return type==EventType.ULTIMATE?24:10;}
        void activation(Player p){effect(p,EventType.ACTIVE,p.getLocation());}
        void projectileTrail(Player p,Location at){if(!enabled())return;at.getWorld().spawnParticle(Particle.END_ROD,at,count(1),0,0,0,0);at.getWorld().spawnParticle(Particle.DUST,at,count(1),0,0,0,0,new Particle.DustOptions(Color.fromRGB(177,105,255),1f));}
        void combo(Player owner,Location at){if(enabled())owner.getWorld().spawnParticle(Particle.CRIT,at,count(8),.25,.3,.25,.1);}
        private void ring(Player owner,Location center,Color color,double radius){int points=Math.max(12,count(28));for(int i=0;i<points;i++){double a=2*Math.PI*i/points;Location p=center.clone().add(Math.cos(a)*radius,0,Math.sin(a)*radius);owner.getWorld().spawnParticle(Particle.DUST,p,1,0,0,0,0,new Particle.DustOptions(color,1.15f));}}
        private void arc(Player owner,Location center,Color color){Vector forward=horizontalDirection(owner);Vector side=new Vector(-forward.getZ(),0,forward.getX());int segments=Math.max(6,count(12));for(int i=0;i<=segments;i++){double a=Math.PI*i/segments;Vector v=forward.clone().multiply(Math.cos(a)).add(side.clone().multiply(Math.sin(a)));Location point=center.clone().add(v.multiply(1.15));owner.getWorld().spawnParticle(Particle.END_ROD,point,1,0,0,0,0);owner.getWorld().spawnParticle(Particle.DUST,point,1,0,0,0,0,new Particle.DustOptions(color,1.1f));}}
    }
}
