package cn.youth996.ui.telemetry;

/**
 * Описание одного CAN-параметра BYD (FID): адрес устройства, идентификатор,
 * способ чтения (transact 5=int / 7=float32), декодер и символьное имя прошивки.
 */
public final class BydFidSpec {

    public enum Decoder {
        INT_RAW,
        INT_SCALED,
        INT_PERCENT,
        INT_ENUM,
        INT_TEMP_C,
        INT_TEMP_C_OFS40,
        INT_KPA,
        INT_RANGE_KM,
        INT_RPM,
        FLOAT_VOLT,
        FLOAT_PERCENT,
        FLOAT_KW,
        FLOAT_KWH,
        FLOAT_AMP,
        FLOAT_LITERS
    }

    public final String field;
    public final int defaultDevice;
    public final int[] candidateDevices;
    public final int defaultFid;
    public final int transact; // 5 = getInt, 7 = getFloatBits
    public final Decoder decoder;
    public final double scale;
    public final Double catalogScale;
    public final String symbol;
    public final boolean isDouble;
    public final boolean pollInInitialBatch;
    public final boolean pollInPeriodicSlow;
    public final boolean subscribePush;
    public final boolean hybridOnly;

    public BydFidSpec(
            String field,
            int defaultDevice,
            int[] candidateDevices,
            int defaultFid,
            int transact,
            Decoder decoder,
            double scale,
            Double catalogScale,
            String symbol,
            boolean isDouble,
            boolean pollInInitialBatch,
            boolean pollInPeriodicSlow,
            boolean subscribePush,
            boolean hybridOnly) {
        this.field = field;
        this.defaultDevice = defaultDevice;
        this.candidateDevices = (candidateDevices != null && candidateDevices.length > 0)
                ? candidateDevices
                : new int[]{defaultDevice};
        this.defaultFid = defaultFid;
        this.transact = transact;
        this.decoder = decoder;
        this.scale = scale;
        this.catalogScale = catalogScale;
        this.symbol = symbol;
        this.isDouble = isDouble;
        this.pollInInitialBatch = pollInInitialBatch;
        this.pollInPeriodicSlow = pollInPeriodicSlow;
        this.subscribePush = subscribePush;
        this.hybridOnly = hybridOnly;
    }

    public static final class Resolved {
        public final BydFidSpec spec;
        public final int device;
        public final int fid;
        public final double effectiveScale;
        public final boolean movedByCatalog;

        public Resolved(BydFidSpec spec, int device, int fid, double effectiveScale, boolean movedByCatalog) {
            this.spec = spec;
            this.device = device;
            this.fid = fid;
            this.effectiveScale = effectiveScale;
            this.movedByCatalog = movedByCatalog;
        }

        public int[] candidateDevicesForPush() {
            if (!movedByCatalog || device == spec.defaultDevice) {
                return spec.candidateDevices;
            }
            int[] merged = new int[spec.candidateDevices.length + 1];
            merged[0] = device;
            System.arraycopy(spec.candidateDevices, 0, merged, 1, spec.candidateDevices.length);
            return merged;
        }
    }
}
