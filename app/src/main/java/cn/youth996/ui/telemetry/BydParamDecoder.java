package cn.youth996.ui.telemetry;

import java.util.HashMap;
import java.util.Map;

/**
 * Декодер сентинелов, масштабов и физических границ BYD autoservice / push-событий
 * (адаптировано из BYDMate SentinelDecoder / ParamDecoder / FieldGuards / HvCurrent).
 */
public final class BydParamDecoder {

    public static final int FEATURE_LINK_ERROR = 0x0000FFFF; // 65535
    private static final int NOT_INITIALIZED_20BIT = 0x000FFFFF; // 1048575
    private static final int WRONG_TRANSACT = -10013; // 0xFFFFD8E3
    private static final int WRONG_DIRECTION = -10011; // 0xFFFFD8E5
    private static final int RANGE_ABSENT = 2046;
    private static final int RPM_ABSENT = 8191;

    private static final int HV_CURRENT_CAN_OFFSET = 5000;
    private static final double HV_CURRENT_CAN_SCALE = 10.0;
    private static final double MAX_HV_CURRENT_AMPS = 1000.0;
    private static final double MAX_BMS_KW = 1000.0;
    private static final double MAX_MOTOR_CURRENT_A = 2000.0;

    private static final Map<String, int[]> INT_RANGES = new HashMap<>();

    static {
        INT_RANGES.put("insulationKohm", new int[]{0, 65000});
        // -40 °C прошивка отдаёт для отсутствующего мотора, поэтому нижняя граница -39
        INT_RANGES.put("motorTempFront", new int[]{-39, 150});
        INT_RANGES.put("motorTempRear", new int[]{-39, 150});
        INT_RANGES.put("inverterTempFront", new int[]{-39, 150});
        INT_RANGES.put("inverterTempRear", new int[]{-39, 150});
        INT_RANGES.put("hvVoltage", new int[]{0, 1000});
        INT_RANGES.put("bmsMaxDischargeKw", new int[]{0, 1000});
        INT_RANGES.put("motorRpmFront", new int[]{-20000, 20000});
        INT_RANGES.put("motorRpmRear", new int[]{-20000, 20000});
        INT_RANGES.put("compressorW", new int[]{0, 20000});
        INT_RANGES.put("tyreTempFL", new int[]{-50, 150});
        INT_RANGES.put("tyreTempFR", new int[]{-50, 150});
        INT_RANGES.put("tyreTempRL", new int[]{-50, 150});
        INT_RANGES.put("tyreTempRR", new int[]{-50, 150});
        INT_RANGES.put("pedalAccel", new int[]{0, 100});
        INT_RANGES.put("pedalBrake", new int[]{0, 100});
        INT_RANGES.put("pm25In", new int[]{0, 999});
        INT_RANGES.put("pm25Out", new int[]{0, 999});
        INT_RANGES.put("avgSpeed", new int[]{0, 300});
        INT_RANGES.put("chargeRestHour", new int[]{0, 99});
        INT_RANGES.put("chargeRestMin", new int[]{0, 59});
        INT_RANGES.put("steeringAngle", new int[]{-720, 720});
    }

    private static volatile boolean sHvCurrentIntMode;

    private BydParamDecoder() {
    }

    public static boolean isHvCurrentIntMode() {
        return sHvCurrentIntMode;
    }

    public static void setHvCurrentIntMode(boolean enabled) {
        sHvCurrentIntMode = enabled;
    }

    public static Integer cleanIntSentinel(int raw) {
        if (raw == FEATURE_LINK_ERROR
                || raw == NOT_INITIALIZED_20BIT
                || raw == WRONG_TRANSACT
                || raw == WRONG_DIRECTION) {
            return null;
        }
        return raw;
    }

    public static Double decodeFloatFromRawInt(int rawBits, BydFidSpec.Decoder decoder) {
        float f = Float.intBitsToFloat(rawBits);
        if (Float.isNaN(f) || Float.isInfinite(f) || f == -1.0f) {
            return null;
        }
        double d = f;
        switch (decoder) {
            case FLOAT_VOLT:
            case FLOAT_PERCENT:
            case FLOAT_KW:
            case FLOAT_KWH:
            case FLOAT_AMP:
                return d;
            case FLOAT_LITERS:
                return d > 0.0 ? d : null;
            default:
                return null;
        }
    }

    public static Double decodeHvCurrentFromCanInt(int raw) {
        if (cleanIntSentinel(raw) == null || raw == 0) {
            return null;
        }
        double amps = (raw - HV_CURRENT_CAN_OFFSET) / HV_CURRENT_CAN_SCALE;
        return Math.abs(amps) <= MAX_HV_CURRENT_AMPS ? amps : null;
    }

    public static Integer decodeInt(BydFidSpec spec, int rawInt) {
        Integer cleaned = cleanIntSentinel(rawInt);
        if (cleaned == null) {
            return null;
        }
        int val = cleaned;
        Integer decoded;
        switch (spec.decoder) {
            case INT_RAW:
            case INT_ENUM:
            case INT_KPA:
                decoded = val;
                break;
            case INT_PERCENT:
                decoded = (val >= 0 && val <= 100) ? val : null;
                break;
            case INT_TEMP_C:
                decoded = (val >= -50 && val <= 80) ? val : null;
                break;
            case INT_TEMP_C_OFS40:
                int c = val - 40;
                decoded = (c >= -50 && c <= 80) ? c : null;
                break;
            case INT_RANGE_KM:
                decoded = (val != RANGE_ABSENT && val >= 0) ? val : null;
                break;
            case INT_RPM:
                decoded = (val != RPM_ABSENT) ? val : null;
                break;
            default:
                decoded = null;
                break;
        }
        if (decoded == null) {
            return null;
        }
        return guardInt(spec.field, decoded);
    }

    public static Double decodeDoubleFromPoll(BydFidSpec.Resolved resolved, int rawWord) {
        BydFidSpec spec = resolved.spec;
        Double decoded = null;
        if (spec.transact == 7) {
            decoded = decodeFloatFromRawInt(rawWord, spec.decoder);
        } else if (spec.decoder == BydFidSpec.Decoder.INT_SCALED) {
            Integer cleaned = cleanIntSentinel(rawWord);
            if (cleaned != null) {
                decoded = cleaned * resolved.effectiveScale;
            }
        } else if (spec.isDouble) {
            Integer intVal = decodeInt(spec, rawWord);
            if (intVal != null) {
                decoded = intVal.doubleValue();
            }
        }
        return decoded != null ? guardDouble(spec.field, decoded) : null;
    }

    public static Double decodeDoubleFromPush(BydFidSpec.Resolved resolved, int intVal, double doubleVal) {
        BydFidSpec spec = resolved.spec;
        Double decoded = null;
        if ("hvCurrent".equals(spec.field) && sHvCurrentIntMode) {
            decoded = decodeHvCurrentFromCanInt(intVal);
        } else if (spec.transact == 7) {
            if (!Double.isNaN(doubleVal) && !Double.isInfinite(doubleVal) && doubleVal != -1.0) {
                if (spec.decoder != BydFidSpec.Decoder.FLOAT_LITERS || doubleVal > 0.0) {
                    decoded = doubleVal;
                }
            }
        } else if (spec.decoder == BydFidSpec.Decoder.INT_SCALED) {
            Integer cleaned = cleanIntSentinel(intVal);
            if (cleaned != null) {
                decoded = cleaned * resolved.effectiveScale;
            }
        } else if (spec.isDouble) {
            Integer i = decodeInt(spec, intVal);
            if (i != null) {
                decoded = i.doubleValue();
            }
        }
        return decoded != null ? guardDouble(spec.field, decoded) : null;
    }

    public static Integer guardInt(String field, int value) {
        int[] range = INT_RANGES.get(field);
        if (range == null) {
            return value;
        }
        return (value >= range[0] && value <= range[1]) ? value : null;
    }

    public static Double guardDouble(String field, double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return null;
        }
        switch (field) {
            case "maxCellVoltage":
            case "minCellVoltage":
                return value > 0.5 ? value : null;
            case "voltage12v":
                return value > 0.0 ? value : null;
            case "bmsMaxChargeKw":
            case "bmsMaxDischargeAllowKw":
                return (value >= 0.0 && value <= MAX_BMS_KW) ? value : null;
            case "motorCurrentFront":
            case "motorCurrentRear":
                return Math.abs(value) <= MAX_MOTOR_CURRENT_A ? value : null;
            default:
                return value;
        }
    }
}
