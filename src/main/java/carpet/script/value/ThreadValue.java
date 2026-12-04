package carpet.script.value;

import carpet.script.CarpetScriptServer;
import carpet.script.Context;
import carpet.script.exception.CarpetExpressionException;
import carpet.script.exception.ExitStatement;
import carpet.script.exception.ExpressionException;
import carpet.script.exception.InternalExpressionException;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.Tag;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicReference;

public class ThreadValue extends LazyListValue {
    private final CompletableFuture<Value> taskFuture;
    private final long id;
    private static long sequence = 0L;
    private final Deque<Value> coState = new ArrayDeque<>();
    private final AtomicReference<Value> coLock = new AtomicReference<>(EOL);
    public final boolean isCoroutine;

    public ThreadValue(Value pool, FunctionValue function, Context ctx, List<Value> args) {
        this.id = sequence++;
        this.isCoroutine = ctx.host.canSynchronouslyExecute();
        this.taskFuture = this.getCompletableFutureFromFunction(pool, function, ctx, args);

        Thread.yield();
    }

    public CompletableFuture<Value> getCompletableFutureFromFunction(Value pool, FunctionValue function, Context ctx, List<Value> args) {
        ExecutorService executor = ctx.host.getExecutor(pool);
        ThreadValue callingThread = this.isCoroutine ? this : null;
        if (executor == null) {
            // app is shutting down - no more threads can be spawned.
            return CompletableFuture.completedFuture(NULL);
        } else {
            return CompletableFuture.supplyAsync(() -> {
                try {
                    return function.execute(ctx, args, callingThread);
                } catch (ExitStatement exit) {
                    // app stopped
                    return exit.retval;
                } catch (ExpressionException exc) {
                    ctx.host.handleExpressionException("Thread failed\n", exc);
                    return NULL;
                } catch (CarpetExpressionException exc) {
                    CarpetScriptServer.LOG.error("JavaScript task failed", exc);
                    return NULL;
                }
            }, executor);
        }
    }

    @Override
    public String getString() {
        return this.taskFuture.getNow(NULL).getString();
    }

    public Value getValue() {
        return this.taskFuture.getNow(NULL);
    }

    @Override
    public boolean getBoolean() {
        return this.taskFuture.getNow(NULL).getBoolean();
    }

    public Value join() {
        try {
            return this.taskFuture.get();
        } catch (ExitStatement exit) {
            this.taskFuture.complete(exit.retval);
            return exit.retval;
        } catch (InterruptedException | ExecutionException e) {
            return NULL;
        }
    }

    public boolean isFinished() {
        return this.taskFuture.isDone();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ThreadValue tv && tv.id == this.id;
    }

    @Override
    public int compareTo(Value o) {
        if (!(o instanceof ThreadValue tv)) {
            throw new InternalExpressionException("Cannot compare tasks to other types");
        }
        return (int) (this.id - tv.id);
    }

    @Override
    public int hashCode() {
        return Long.hashCode(this.id);
    }

    @Override
    public Tag toTag(boolean force, RegistryAccess regs) {
        if (!force) {
            throw new NBTSerializableValue.IncompatibleTypeException(this);
        }
        return this.getValue().toTag(true, regs);
    }

    @Override
    public String getTypeString() {
        return "task";
    }

    @Override
    public void fatality() {
        // we signal that won't be interested in the co-thread anymore
        // but threads run client code, so we can't just kill them
    }

    @Override
    public void reset() {
        //throw new InternalExpressionException("Illegal operation on a task");
    }


    @Override
    public Iterator<Value> iterator() {
        if (!this.isCoroutine) {
            throw new InternalExpressionException("Cannot iterate over this task");
        }
        return this;
    }

    @Override
    public boolean hasNext() {
        return !(this.coState.isEmpty() && this.taskFuture.isDone());
    }

    @Override
    public Value next() {
        Value popped = null;
        synchronized (this.coState) {
            while (true) {
                if (!this.coState.isEmpty()) {
                    popped = this.coState.pop();
                } else if (this.taskFuture.isDone()) {
                    popped = EOL;
                }
                if (popped != null) {
                    break;
                }
                try {
                    this.coState.wait(1);
                } catch (InterruptedException ignored) {
                }
            }
            this.coState.notifyAll();
        }
        return popped;
    }

    public void send(Value value) {
        synchronized (this.coLock) {
            this.coLock.set(value);
            this.coLock.notifyAll();
        }
    }

    public Value ping(Value value, boolean lock) {
        synchronized (this.coState) {
            try {
                if (!lock) {
                    this.coState.add(value);
                    return NULL;
                }
                while (true) {
                    if (this.coState.isEmpty()) {
                        this.coState.add(value);
                        break;
                    }
                    try {
                        this.coState.wait(1);
                    } catch (InterruptedException ignored) {
                    }
                }
            } finally {
                this.coState.notifyAll();
            }
        }

        // locked mode

        synchronized (this.coLock) {
            Value ret;
            try {
                while (true) {
                    Value current = this.coLock.get();
                    if (current != EOL) {
                        ret = current;
                        this.coLock.set(EOL);
                        break;
                    }
                    try {
                        this.coLock.wait(1);
                    } catch (InterruptedException ignored) {
                    }
                }
            } finally {
                this.coLock.notifyAll();
            }
            return ret;
        }
    }
}
