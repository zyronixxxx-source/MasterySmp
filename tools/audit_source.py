#!/usr/bin/env python3
"""Fast regression checks for known MasterySMP edge cases."""
from pathlib import Path

source = Path("src/main/java/dev/zyronix/masterysmp/MasterySMP.java").read_text(encoding="utf-8")
builder = Path("tools/build_resource_pack.py").read_text(encoding="utf-8")

checks = {
    "hostile mob XP handler": "onMobDeath(EntityDeathEvent e)" in source and "settings.xp-per-hostile-kill" in source,
    "player deaths excluded from hostile XP": "if(e.getEntity() instanceof Player)return;" in source,
    "cross-world movement guarded": "e.getFrom().getWorld()!=to.getWorld()" in source,
    "main-hand-only ability activation": "e.getHand()!=EquipmentSlot.HAND" in source,
    "cooldown does not cancel normal right-click interactions": 'if(now<ready){p.sendMessage("§cReady in "+((ready-now+999)/1000)+"s.");return false;}' in source,
    "uncharged ultimate does not cancel normal right-click interactions": 'if(ultimate&&pr.charge<getConfig().getDouble("abilities.ultimate.charge",100)){p.sendMessage("§cYour ultimate needs more charge.");return false;}' in source,
    "projectile task captures entity rather than event object": "Projectile projectile=e.getEntity();" in source and "projectile.isValid()" in source and "projectile.getLocation()" in source,
    "sword slash deduplicates targets across overlapping hit zones": "Set<UUID> hit=new HashSet<>();" in source and "hit.add(l.getUniqueId())" in source,
    "shield damage reduction is clamped to valid range": "Math.max(0.0,Math.min(1.0,getConfig().getDouble(\"abilities.shield.reduction\",.35)))" in source,
    "combat range and damage are bounded": "Math.max(0.0,Math.min(64.0,getConfig().getDouble(\"abilities.combat.range\",7)))" in source and "Math.max(0.0,Math.min(100.0,getConfig().getDouble(\"abilities.combat.damage\",3)))" in source,
    "ultimate charge cannot go below zero or above 100": "pr.charge=Math.max(0,Math.min(100,pr.charge+amount))" in source,
    "inventory drag event import exists": "import org.bukkit.event.inventory.InventoryDragEvent;" in source,
    "profile GUI drag protection": "onInventoryDrag(InventoryDragEvent e)" in source and "e.setCancelled(true)" in source[source.index("onInventoryDrag(InventoryDragEvent e)"):source.index("private boolean activate")],
    "console admin subcommands accepted": 'args.length>=2&&args[0].equalsIgnoreCase("admin")' in source,
    "projectile impact restricted to Bow mastery": "if(profile(p).mastery==Mastery.BOW)visuals.effect" in source,
    "safe horizontal direction fallback": "direction.lengthSquared()<1.0E-8" in source and "horizontalDirection(p)" in source,
    "vanilla-safe GUI items": "setItemModel(" not in source,
    "no private-use glyph dependency in plugin": "\\uE000" not in source,
    "resource pack 26.2 metadata": "'min_format':88,'max_format':88" in builder,
    "resource pack validates model targets": "Missing raw model" in builder,
    "HUD cooldown setting is honored": "getBoolean(\"hud.show-cooldown\",true)" in source,
    "ultimate duration setting is honored": 'ult?"abilities.ultimate.duration":"abilities.active.duration"' in source,
    "inactive draft YAML files are not copied to live config": 'saveResource("masteries.yml"' not in source and 'saveResource("abilities.yml"' not in source,
    "admin reload reschedules configured intervals": 'case "reload" -> {reloadConfig();scheduleTasks();' in source,
    "inventory GUI uses current Adventure title API": ".getTitle()" not in source and ".title().equals(LegacyComponentSerializer.legacySection().deserialize(" in source,
    "ultimate uses Adventure title API": ".sendTitle(" not in source and "Title.title(" in source,
    "inventory creation uses Component title overload": 'Bukkit.createInventory(null,45,LegacyComponentSerializer.legacySection().deserialize("§0✦ MASTERY PROFILE"))' in source,
}
failed = [name for name, passed in checks.items() if not passed]
for name, passed in checks.items():
    print(("PASS" if passed else "FAIL") + ": " + name)
if failed:
    raise SystemExit(f"{len(failed)} regression check(s) failed: {', '.join(failed)}")
print(f"All {len(checks)} MasterySMP regression checks passed.")
