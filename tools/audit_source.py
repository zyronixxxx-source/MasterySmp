#!/usr/bin/env python3
"""Fast regression checks for known MasterySMP edge cases."""
from pathlib import Path

source = Path("src/main/java/dev/zyronix/masterysmp/MasterySMP.java").read_text(encoding="utf-8")
builder = Path("tools/build_resource_pack.py").read_text(encoding="utf-8")

checks = {
    "hostile mob XP handler": "onMobDeath(EntityDeathEvent e)" in source and "settings.xp-per-hostile-kill" in source,
    "passive mobs and players excluded from hostile XP": "if(!(e.getEntity() instanceof Monster))return;" in source,
    "cross-world movement guarded": "e.getFrom().getWorld()!=to.getWorld()" in source,
    "Survival movement particles are throttled": "movementVisualReady.getOrDefault(player.getUniqueId(),0L)" in source and "now+250L" in source,
    "Sword active ability renders its slash arc": "type==EventType.PROJECTILE_IMPACT||type==EventType.ACTIVE" in source and "arc(owner,center,c)" in source,
    "Shield active ability renders its barrier pulse": "else if(type==EventType.ACTIVE){w.spawnParticle(Particle.TOTEM_OF_UNDYING,center,count(14)" in source and "ring(owner,center,c,2.0)" in source,
    "movement particle throttle is cleaned up on quit": "movementVisualReady.remove(e.getPlayer().getUniqueId())" in source,
    "main-hand-only ability activation": "e.getHand()!=EquipmentSlot.HAND" in source,
    "cancelled right-click events do not activate": "onInteract(PlayerInteractEvent e){\n        if(e.isCancelled())return;" in source,
    "combat and interaction handlers run after protection checks": "@EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void onDamage" in source and "@EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void onInteract" in source and "@EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void onInventory" in source,
    "cancelled GUI clicks do not activate": "onInventory(InventoryClickEvent e){if(e.isCancelled())return;" in source,
    "shared ability activation enforces permission": 'if(!p.hasPermission("masterysmp.use")&&!p.hasPermission("masterysmp.admin"))' in source,
    "cooldown does not cancel normal right-click interactions": 'if(now<ready){p.sendMessage("§cReady in "+((ready-now+999)/1000)+"s.");return false;}' in source,
    "uncharged ultimate does not cancel normal right-click interactions": 'double requiredCharge=finiteClamp(getConfig().getDouble("abilities.ultimate.charge",100),1,100,100);if(ultimate&&pr.charge<requiredCharge){p.sendMessage("§cYour ultimate needs more charge.");return false;}' in source,
    "projectile task captures entity rather than event object": "Projectile projectile=e.getEntity();" in source and "projectile.isValid()" in source and "projectile.getLocation()" in source,
    "sword slash deduplicates targets across overlapping hit zones": "Set<UUID> hit=new HashSet<>();" in source and "hit.add(l.getUniqueId())" in source,
    "shield damage reduction rejects non-finite values": "finiteClamp(getConfig().getDouble(\"abilities.shield.reduction\",.35),0,1,.35)" in source,
    "combat range and damage are bounded": "finiteClamp(getConfig().getDouble(\"abilities.combat.range\",7),0,64,7)" in source and "finiteClamp(getConfig().getDouble(\"abilities.combat.damage\",3),0,100,3)" in source,
    "ultimate charge cannot go below zero or above 100": "pr.charge=finiteClamp(pr.charge+safeAmount,0,100,0)" in source,
    "non-finite numeric config values use safe fallbacks": "Double.isFinite(value)" in source,
    "stored profile level and XP are sanitized": "p.level=Math.max(1,Math.min(10000,data.getInt(id+\".level\",1)))" in source and "p.xp=Math.max(0,data.getLong(id+\".xp\",0))" in source,
    "stored ultimate charge is finite and bounded": "p.charge=finiteClamp(data.getDouble(id+\".charge\",0),0,100,0)" in source,
    "active and ultimate cooldowns survive restart": "p.activeReady=Math.max(0,data.getLong(id+\".active-ready\",0))" in source and "p.ultimateReady=Math.max(0,data.getLong(id+\".ultimate-ready\",0))" in source and "data.set(k+\".active-ready\",p.activeReady)" in source and "data.set(k+\".ultimate-ready\",p.ultimateReady)" in source,
    "progression XP requirement cannot be zero or negative": "Math.max(1,Math.min(1_000_000_000L,getConfig().getLong(\"progression.base-xp\",100)))" in source,
    "progression maximum level is bounded": "Math.max(1,Math.min(10000,getConfig().getInt(\"progression.max-level\",50)))" in source,
    "survival heal is clamped to valid health range": "finiteClamp(getConfig().getDouble(\"abilities.survival.heal\",4),0,maxHealth,4)" in source,
    "combat range and damage reject NaN and infinity": "finiteClamp(getConfig().getDouble(\"abilities.combat.range\",7),0,64,7)" in source and "finiteClamp(getConfig().getDouble(\"abilities.combat.damage\",3),0,100,3)" in source,
    "ability cooldown seconds are bounded": "Math.min(604800,getConfig().getLong(\"abilities.ultimate.cooldown\",90))" in source and "Math.min(604800,getConfig().getLong(\"abilities.active.cooldown\",18))" in source,
    "potion durations cannot overflow tick conversion": "Math.min(1_000_000,getConfig().getLong(ult?\"abilities.ultimate.duration\":\"abilities.active.duration\",5))" in source,
    "HUD clears stale action bar when disabled": "if(!getConfig().getBoolean(\"hud.enabled\",true)){for(UUID id:new HashSet<>(hudPlayers))" in source and "hudPlayers.clear();return;" in source,
    "HUD clears stale action bar when mastery is missing": "if(pr.mastery==null){if(hudPlayers.remove(p.getUniqueId()))p.sendActionBar(Component.empty());continue;}" in source,
    "HUD ownership is cleared on quit and plugin disable": "hudPlayers.remove(e.getPlayer().getUniqueId())" in source and "for(UUID id:hudPlayers)" in source and "hudPlayers.clear()" in source,
    "inventory drag event import exists": "import org.bukkit.event.inventory.InventoryDragEvent;" in source,
    "profile GUI drag protection": "onInventoryDrag(InventoryDragEvent e)" in source and "e.setCancelled(true)" in source[source.index("onInventoryDrag(InventoryDragEvent e)"):source.index("private boolean activate")],
    "foreign inventory cannot spoof mastery menu by title": "getView().title().equals" not in source and "getTopInventory().getHolder() instanceof MasteryMenuHolder" in source,
    "console admin subcommands accepted": 'args.length>=2&&args[0].equalsIgnoreCase("admin")' in source,
    "reassigning mastery clears stale cooldown and combo": "pr.activeReady=0;pr.ultimateReady=0;pr.combo=0;pr.lastHit=0;" in source,
    "projectile impact restricted to Bow mastery": "if(profile(p).mastery==Mastery.BOW)visuals.effect" in source,
    "safe horizontal direction fallback": "direction.lengthSquared()<1.0E-8" in source and "horizontalDirection(p)" in source,
    "custom GUI models only apply after pack acceptance": "if(packLoaded.contains(player.getUniqueId()))" in source and "meta.setItemModel(new NamespacedKey(\"mastery\",model))" in source,
    "resource pack status tracks successful load": "status==PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED" in source and "packLoaded.remove(id)" in source,
    "server-properties pack status is polled": "startPackStatusCheck(Player player)" in source and "player.hasResourcePack()" in source and "elapsed[0]>=1200" in source,
    "online players are pack-checked on plugin enable": "for(Player p:Bukkit.getOnlinePlayers()){ensureProfile(p);startPackStatusCheck(p);}" in source,
    "pack polling avoids offline inventory access": "if(player.isOnline())refreshProfileMenu(player);" in source,
    "resource-pack polling task is cleaned up": "packCheckTasks.remove(e.getPlayer().getUniqueId())" in source and "for(BukkitTask task:packCheckTasks.values())task.cancel()" in source,
    "open GUI refreshes after pack status changes": "refreshProfileMenu(Player player)" in source and "getOpenInventory().getTopInventory().getHolder() instanceof MasteryMenuHolder" in source,
    "pack-loaded state is cleaned up": "packLoaded.remove(e.getPlayer().getUniqueId())" in source and "packLoaded.clear()" in source,
    "private-use HUD glyph is gated by pack status": "if(packLoaded.contains(p.getUniqueId()))" in source and "0xE000" in source,
    "resource pack 26.2 metadata": "'min_format':88,'max_format':88" in builder,
    "resource pack validates model targets": "Missing raw model" in builder,
    "resource pack contains every mastery item definition": "expected_models={kind+'_'+role for kind in colors for role in ('token','passive','active','ultimate')}" in builder and "actual_models==expected_models" in builder,
    "resource pack validates referenced textures": "Missing texture {texture} referenced by {model_path}" in builder,
    "resource pack validates Java 26.2 metadata": "meta.get('min_format')==88 and meta.get('max_format')==88" in builder,
    "resource pack validates ZIP integrity": "archive.testzip()" in builder and "'pack.mcmeta' in archive.namelist()" in builder,
    "resource pack validates PNG CRC and pixel payload": "zlib.crc32(tag+payload)" in builder and "zlib.decompress(b''.join(compressed))" in builder,
    "HUD bitmap glyphs require confirmed pack load": "if(packLoaded.contains(p.getUniqueId()))" in source and 'Key.key("mastery","mastery")' in source and "0xE000" in source and "0xE004" in source,
    "HUD has vanilla text fallback without pack": 'deserialize("["+pr.mastery.label.toUpperCase(Locale.ROOT)+"] "+bar)' in source,
    "HUD cooldown setting is honored": "getBoolean(\"hud.show-cooldown\",true)" in source,
    "ultimate duration setting is honored": 'ult?"abilities.ultimate.duration":"abilities.active.duration"' in source,
    "inactive draft YAML files are not copied to live config": 'saveResource("masteries.yml"' not in source and 'saveResource("abilities.yml"' not in source,
    "admin reload reschedules configured intervals": 'case "reload" -> {reloadConfig();scheduleTasks();' in source,
    "inventory GUI uses unspoofable holder identity": "getTopInventory().getHolder() instanceof MasteryMenuHolder" in source and "class MasteryMenuHolder implements InventoryHolder" in source,
    "ultimate uses Adventure title API": ".sendTitle(" not in source and "Title.title(" in source,
    "inventory creation uses custom holder and Component title": 'Bukkit.createInventory(holder,45,LegacyComponentSerializer.legacySection().deserialize("§0✦ MASTERY PROFILE"))' in source and "holder.setInventory(inv)" in source,
}
failed = [name for name, passed in checks.items() if not passed]
for name, passed in checks.items():
    print(("PASS" if passed else "FAIL") + ": " + name)
if failed:
    raise SystemExit(f"{len(failed)} regression check(s) failed: {', '.join(failed)}")
print(f"All {len(checks)} MasterySMP regression checks passed.")
