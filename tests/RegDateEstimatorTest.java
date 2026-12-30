// Pure-Java unit tests for RegDateEstimator
import org.telegram.messenger.mogram.RegDateEstimator;
import org.telegram.messenger.mogram.RegDateEstimator.Bound;
import org.telegram.messenger.mogram.RegDateEstimator.Estimate;

public final class RegDateEstimatorTest {
    private static void check(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError(msg);
        }
    }

    public static void main(String[] args) {
        // Below first anchor -> NOT_AFTER Oct 2013
        Estimate early = RegDateEstimator.estimateUser(10000L, 0L);
        check(early.bound == Bound.NOT_AFTER, "very low ID should be NOT_AFTER");
        String enEarly = RegDateEstimator.formatEstimate(early, false);
        check(enEarly.startsWith("not later than"), "en label mismatch: " + enEarly);

        // Above last anchor -> NOT_BEFORE Nov/Dec 2025
        Estimate future = RegDateEstimator.estimateUser(9900000000L, 0L);
        check(future.bound == Bound.NOT_BEFORE, "very high ID should be NOT_BEFORE");
        String ruFuture = RegDateEstimator.formatEstimate(future, true);
        check(ruFuture.startsWith("не раньше "), "ru label mismatch: " + ruFuture);

        // Exact anchor interpolation
        Estimate mid = RegDateEstimator.estimateUser(1000000000L, 0L);
        check(mid.bound == Bound.APPROX, "mid ID should be APPROX");
        String ruMid = RegDateEstimator.formatEstimate(mid, true);
        check(ruMid.startsWith("примерно "), "ru approx mismatch: " + ruMid);

        // Earlier profile photo overrides anchor estimate
        Estimate bounded = RegDateEstimator.estimateUser(1000000000L, 1400000000L);
        check(bounded.bound == Bound.NOT_AFTER && bounded.unixSeconds == 1400000000L,
            "earlier photo should clamp to NOT_AFTER");

        // DC city mapping
        check("DC2 Amsterdam".equals(RegDateEstimator.dcCity(2, false)), "DC2 EN mismatch");
        check("DC5 Сингапур".equals(RegDateEstimator.dcCity(5, true)), "DC5 RU mismatch");

        System.out.println("RegDateEstimatorTest OK");
    }
}
