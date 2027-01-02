package com.mineplexbridges.matchmaking;

import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.localization.MessageService;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Groups of friends who queue together. */
public final class PartyManager {

    public static final class Party {
        private UUID leader;
        private final Set<UUID> members = new LinkedHashSet<>();

        public UUID leader() {
            return leader;
        }

        public Set<UUID> members() {
            return Set.copyOf(members);
        }
    }

    private record Invite(Party party, long until) { }

    private final ConfigManager config;
    private final MessageService messages;
    private final Map<UUID, Party> parties = new HashMap<>();
    private final Map<UUID, Map<UUID, Invite>> invites = new HashMap<>();

    public PartyManager(ConfigManager config, MessageService messages) {
        this.config = config;
        this.messages = messages;
    }

    public Party of(UUID player) {
        return parties.get(player);
    }

    /** Parties with at least two of the given players, for team distribution. */
    public Collection<Set<UUID>> among(Collection<UUID> players) {
        List<Set<UUID>> groups = new ArrayList<>();
        for (Party party : new HashSet<>(parties.values())) {
            Set<UUID> group = new LinkedHashSet<>(party.members);
            group.retainAll(players);
            if (group.size() > 1) {
                groups.add(group);
            }
        }
        return groups;
    }

    /** Online members who move with this player: the whole party for its leader, otherwise only the player. */
    public List<Player> group(Player player) {
        Party party = of(player.getUniqueId());
        if (party == null || !party.leader.equals(player.getUniqueId())) {
            return List.of(player);
        }
        return party.members.stream().map(Bukkit::getPlayer).filter(java.util.Objects::nonNull).toList();
    }

    private List<Player> online(Party party) {
        return party.members.stream().map(Bukkit::getPlayer).filter(java.util.Objects::nonNull).toList();
    }

    public void invite(Player from, Player to) {
        Party party = of(from.getUniqueId());
        if (from.equals(to)) {
            messages.send(from, "party.self");
            return;
        }
        if (party != null && !party.leader.equals(from.getUniqueId())) {
            messages.send(from, "party.not-leader");
            return;
        }
        if (of(to.getUniqueId()) != null) {
            messages.send(from, "party.already-in-party", "player", to.getName());
            return;
        }
        if (party != null && party.members.size() >= config.get().matchmaking().getInt("party.max-size", 10)) {
            messages.send(from, "party.full");
            return;
        }
        if (party == null) {
            party = new Party();
            party.leader = from.getUniqueId();
            party.members.add(from.getUniqueId());
            parties.put(from.getUniqueId(), party);
        }
        int seconds = config.get().matchmaking().getInt("party.invite-seconds", 60);
        Map<UUID, Invite> open = invites.computeIfAbsent(to.getUniqueId(), k -> new HashMap<>());
        Invite old = open.get(from.getUniqueId());
        if (old != null && old.until > System.currentTimeMillis()) {
            messages.send(from, "party.already-invited", "player", to.getName());
            return;
        }
        open.put(from.getUniqueId(), new Invite(party, System.currentTimeMillis() + seconds * 1000L));
        messages.send(from, "party.invited", "player", to.getName());
        var accept = net.kyori.adventure.text.event.ClickEvent.runCommand("/bridges party accept " + from.getName());
        messages.list(to, "party.invitation", "player", from.getName(), "seconds", seconds).forEach(line -> to.sendMessage(line.clickEvent(accept)));
    }

    public void accept(Player player, Player from) {
        Map<UUID, Invite> open = invites.getOrDefault(player.getUniqueId(), Map.of());
        Invite invite = open.get(from.getUniqueId());
        if (invite == null || invite.until < System.currentTimeMillis() || !parties.containsValue(invite.party)) {
            messages.send(player, "party.no-invite", "player", from.getName());
            return;
        }
        if (of(player.getUniqueId()) != null || invite.party.members.size() >= config.get().matchmaking().getInt("party.max-size", 10)) {
            messages.send(player, "party.full");
            return;
        }
        invites.remove(player.getUniqueId());
        invite.party.members.add(player.getUniqueId());
        parties.put(player.getUniqueId(), invite.party);
        messages.send(online(invite.party), "party.joined", "player", player.getName());
    }

    public void leave(UUID player, String name) {
        Party party = parties.remove(player);
        if (party == null) {
            return;
        }
        party.members.remove(player);
        messages.send(online(party), "party.left", "player", name);
        if (party.members.size() < 2) {
            party.members.forEach(parties::remove);
            messages.send(online(party), "party.disbanded");
        } else if (party.leader.equals(player)) {
            party.leader = online(party).stream().map(Player::getUniqueId).findFirst().orElse(party.members.iterator().next());
            messages.send(online(party), "party.leader", "player", String.valueOf(Bukkit.getOfflinePlayer(party.leader).getName()));
        }
    }

    /** Removes a member; only the leader may do that. */
    public boolean kick(Player leader, UUID member, String name) {
        Party party = of(leader.getUniqueId());
        if (party == null || !party.leader.equals(leader.getUniqueId()) || !party.members.contains(member) || member.equals(leader.getUniqueId())) {
            return false;
        }
        leave(member, name);
        return true;
    }

    public void chat(Player from, String text) {
        Party party = of(from.getUniqueId());
        if (party == null) {
            messages.send(from, "party.none");
            return;
        }
        messages.send(online(party), "chat.party", "player", from.getName(), "message", text);
    }

    public void quit(UUID player, String name) {
        invites.remove(player);
        leave(player, name);
    }
}
