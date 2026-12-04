package carpet.script;

import carpet.script.external.Vanilla;
import carpet.script.value.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.*;

public class EntityEventsGroup {
    private record EventKey(String host, String user) {
    }

    private final Map<Event, Map<EventKey, CarpetEventServer.Callback>> actions;
    private final Entity entity;

    public EntityEventsGroup(Entity e) {
        this.actions = new HashMap<>();
        this.entity = e;
    }

    public void onEvent(Event type, Object... args) {
        if (this.actions.isEmpty()) {
            return; // most of the cases, trying to be nice
        }
        Map<EventKey, CarpetEventServer.Callback> actionSet = this.actions.get(type);
        if (actionSet == null) {
            return;
        }
        CarpetScriptServer scriptServer = Vanilla.MinecraftServer_getScriptServer(this.entity.level().getServer());
        if (scriptServer.stopAll) {
            return; // executed after world is closin down
        }
        for (Iterator<Map.Entry<EventKey, CarpetEventServer.Callback>> iterator = actionSet.entrySet().iterator(); iterator.hasNext(); ) {
            Map.Entry<EventKey, CarpetEventServer.Callback> action = iterator.next();
            EventKey key = action.getKey();
            ScriptHost host = scriptServer.getAppHostByName(key.host());
            if (host == null) {
                iterator.remove();
                continue;
            }
            if (key.user() != null && this.entity.level().getServer().getPlayerList().getPlayerByName(key.user()) == null) {
                iterator.remove();
                continue;
            }
            if (type.call(action.getValue(), this.entity, args) == CarpetEventServer.CallbackResult.FAIL) {
                iterator.remove();
            }
        }
        if (actionSet.isEmpty()) {
            this.actions.remove(type);
        }
    }

    public void addEvent(Event type, ScriptHost host, FunctionValue fun, List<Value> extraargs) {
        EventKey key = new EventKey(host.getName(), host.user);
        if (fun != null) {
            CarpetEventServer.Callback call = new CarpetEventServer.Callback(key.host(), key.user(), fun, extraargs,
                    (CarpetScriptServer) host.scriptServer());
            this.actions.computeIfAbsent(type, k -> new HashMap<>()).put(key, call);
        } else {
            this.actions.computeIfAbsent(type, k -> new HashMap<>()).remove(key);
            if (this.actions.get(type).isEmpty()) {
                this.actions.remove(type);
            }
        }
    }


    public static class Event {
        public static final Map<String, Event> byName = new HashMap<>();
        public static final Event ON_DEATH = new Event("on_death", 1) {
            @Override
            public List<Value> makeArgs(Entity entity, Object... providedArgs) {
                return Arrays.asList(
                        new EntityValue(entity),
                        new StringValue((String) providedArgs[0])
                );
            }
        };
        public static final Event ON_REMOVED = new Event("on_removed", 0);
        public static final Event ON_TICK = new Event("on_tick", 0);
        public static final Event ON_DAMAGE = new Event("on_damaged", 3) {
            @Override
            public List<Value> makeArgs(Entity entity, Object... providedArgs) {
                float amount = (Float) providedArgs[0];
                DamageSource source = (DamageSource) providedArgs[1];
                return Arrays.asList(
                        new EntityValue(entity),
                        new NumericValue(amount),
                        new StringValue(source.getMsgId()),
                        source.getEntity() == null ? Value.NULL : new EntityValue(source.getEntity())
                );
            }
        };
        public static final Event ON_MOVE = new Event("on_move", 3) {
            @Override
            public List<Value> makeArgs(Entity entity, Object... providedArgs) {
                return Arrays.asList(
                        new EntityValue(entity),
                        ValueConversions.of((Vec3) providedArgs[0]),
                        ValueConversions.of((Vec3) providedArgs[1]),
                        ValueConversions.of((Vec3) providedArgs[2])
                );
            }
        };

        public final int argcount;
        public final String id;

        public Event(String identifier, int args) {
            this.id = identifier;
            this.argcount = args + 1; // entity is not extra
            byName.put(identifier, this);
        }

        public CarpetEventServer.CallbackResult call(CarpetEventServer.Callback tickCall, Entity entity, Object... args) {
            assert args.length == this.argcount - 1;
            return tickCall.execute((entity instanceof ServerPlayer player ? player.createCommandSourceStack() : entity.level().getServer().createCommandSourceStack()), this.makeArgs(entity, args));
        }

        protected List<Value> makeArgs(Entity entity, Object... args) {
            return Collections.singletonList(new EntityValue(entity));
        }
    }
}
