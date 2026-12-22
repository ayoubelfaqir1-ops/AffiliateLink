package ma.youcode.affiliatelink.common.metrics;

import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.config.MeterFilter;
import io.micrometer.core.instrument.distribution.DistributionStatisticConfig;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import ma.youcode.affiliatelink.common.metrics.AffiliateMetrics.CampaignPauseCause;
import ma.youcode.affiliatelink.common.metrics.AffiliateMetrics.CommissionDecision;
import ma.youcode.affiliatelink.common.metrics.AffiliateMetrics.CommissionModele;
import ma.youcode.affiliatelink.common.metrics.AffiliateMetrics.PostbackRaison;
import ma.youcode.affiliatelink.common.metrics.AffiliateMetrics.PostbackResultat;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("US4: AffiliateMetrics Unit Tests (SimpleMeterRegistry)")
class AffiliateMetricsTest {

    private SimpleMeterRegistry registry;
    private AffiliateMetrics metrics;

    @BeforeEach
    void setUp() {
        registry = new SimpleMeterRegistry();
        metrics = new AffiliateMetrics(registry);
    }

    @Test
    @DisplayName("All 6 affiliate metrics are registered on startup")
    void preRegistersAllMetricNames() {
        assertThat(registry.find("affiliate.clics").counter()).isNotNull();
        assertThat(registry.find("affiliate.postbacks").timer()).isNotNull();
        assertThat(registry.find("affiliate.postbacks.limites").counter()).isNotNull();
        assertThat(registry.find("affiliate.commissions").counter()).isNotNull();
        assertThat(registry.find("affiliate.commissions.decisions").counter()).isNotNull();
        assertThat(registry.find("affiliate.campagnes.pauses").counter()).isNotNull();
    }

    @Test
    @DisplayName("affiliate.clics increments billable=true and billable=false separately")
    void recordsClicksByFacturableTag() {
        metrics.recordClick(true);
        metrics.recordClick(true);
        metrics.recordClick(false);

        assertThat(registry.get("affiliate.clics").tag("facturable", "true").counter().count()).isEqualTo(2.0);
        assertThat(registry.get("affiliate.clics").tag("facturable", "false").counter().count()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("affiliate.postbacks Timer records resultat and raison tags")
    void recordsPostbacksTimer() {
        Timer.Sample s1 = metrics.startPostbackTimer();
        metrics.recordPostback(s1, PostbackResultat.ACCEPTE, PostbackRaison.AUCUNE);

        Timer.Sample s2 = metrics.startPostbackTimer();
        metrics.recordPostback(s2, PostbackResultat.DOUBLON, PostbackRaison.AUCUNE);

        Timer.Sample s3 = metrics.startPostbackTimer();
        metrics.recordPostback(s3, PostbackResultat.REFUSE, PostbackRaison.BUDGET_EPUISE);

        assertThat(registry.get("affiliate.postbacks")
                .tag("resultat", "accepte").tag("raison", "AUCUNE").timer().count()).isEqualTo(1L);
        assertThat(registry.get("affiliate.postbacks")
                .tag("resultat", "doublon").tag("raison", "AUCUNE").timer().count()).isEqualTo(1L);
        assertThat(registry.get("affiliate.postbacks")
                .tag("resultat", "refuse").tag("raison", "BUDGET_EPUISE").timer().count()).isEqualTo(1L);
    }

    @Test
    @DisplayName("affiliate.postbacks Timer enables percentile histogram buckets for Grafana p95")
    void postbacksTimerEnablesPercentileHistogramForP95() {
        SimpleMeterRegistry filteredRegistry = new SimpleMeterRegistry();
        java.util.concurrent.atomic.AtomicReference<DistributionStatisticConfig> captured =
                new java.util.concurrent.atomic.AtomicReference<>();
        filteredRegistry.config().meterFilter(new MeterFilter() {
            @Override
            public DistributionStatisticConfig configure(Meter.Id id, DistributionStatisticConfig config) {
                if ("affiliate.postbacks".equals(id.getName())) {
                    captured.set(config);
                }
                return config;
            }
        });

        new AffiliateMetrics(filteredRegistry);

        assertThat(captured.get()).isNotNull();
        assertThat(captured.get().isPercentileHistogram()).isTrue();
    }

    @Test
    @DisplayName("affiliate.postbacks.limites, commissions, decisions, and campaign pauses increment with enum tags")
    void recordsCountersWithEnumTags() {
        metrics.recordPostbackRateLimited();
        metrics.recordCommission(CommissionModele.CPC);
        metrics.recordCommission(CommissionModele.CPA);
        metrics.recordCommissionDecision(CommissionDecision.VALIDEE);
        metrics.recordCommissionDecision(CommissionDecision.REFUSEE);
        metrics.recordCampaignPause(CampaignPauseCause.BUDGET_EPUISE);
        metrics.recordCampaignPause(CampaignPauseCause.ADVERTISER_SUSPENDU);

        assertThat(registry.get("affiliate.postbacks.limites").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("affiliate.commissions").tag("modele", "CPC").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("affiliate.commissions").tag("modele", "CPA").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("affiliate.commissions.decisions").tag("decision", "validee").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("affiliate.commissions.decisions").tag("decision", "refusee").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("affiliate.campagnes.pauses").tag("cause", "budget_epuise").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("affiliate.campagnes.pauses").tag("cause", "advertiser_suspendu").counter().count()).isEqualTo(1.0);
    }
}
