package carpet.script.value;

public class LContainerValue extends FrameworkValue {
    private final ContainerValueInterface container;
    private final Value address;
    public static final LContainerValue NULL_CONTAINER = new LContainerValue(null, null);

    public LContainerValue(ContainerValueInterface c, Value v) {
        this.container = c;
        this.address = v;
    }

    public ContainerValueInterface container() {
        return this.container;
    }

    public Value address() {
        return this.address;
    }
}
