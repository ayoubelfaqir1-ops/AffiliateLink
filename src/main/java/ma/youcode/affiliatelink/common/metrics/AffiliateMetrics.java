package ma.youcode.affiliatelink.common.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * Central Micrometer metrics for AffiliateLink (enum/boolean tags only, never IDs).
 */
@Component
public class AffiliateMetrics {

    public enum PostbackResultat { ACCEPTE, DOUBLON, REFUSE }
    public enum PostbackRaison {
        CLIC_INCONNU, AUTRE_MARQUE, FENETRE_DEPASSEE,
        TYPE_INCOMPATIBLE, BUDGET_EPUISE, CAMPAGNE_INACTIVE, MONTANT_INVALIDE, AUCUNE
    }
    public enum CommissionModele { CPC, CPL, CPA }
    public enum CommissionDecision { VALIDEE, REFUSEE }
    public enum CampaignPauseCause { BUDGET_EPUISE, ADVERTISER_SUSPENDU }

    private final MeterRegistry registry;

    public AffiliateMetrics(MeterRegistry registry) {
        this.registry = registry;
        // Pre-register so /actuator/metrics shows all 6 names immediately on startup
        Counter.builder("affiliate.postbacks.limites").register(registry);
        Counter.builder("affiliate.clics").tag("facturable", "true").register(registry);
        Timer.builder("affiliate.postbacks")
                .tag("resultat", "accepte")
                .tag("raison", "AUCUNE")
                .publishPercentileHistogram()
                .register(registry);
        Counter.builder("affiliate.commissions").tag("modele", "CPC").register(registry);
        Counter.builder("affiliate.commissions.decisions").tag("decision", "validee").register(registry);
        Counter.builder("affiliate.campagnes.pauses").tag("cause", "budget_epuise").register(registry);
    }

    public void recordClick(boolean billable) {
        Counter.builder("affiliate.clics")
                .tag("facturable", Boolean.toString(billable))
                .register(registry)
                .increment();
    }

    public Timer.Sample startPostbackTimer() {
        return Timer.start(registry);
    }

    public void recordPostback(Timer.Sample sample, PostbackResultat resultat, PostbackRaison raison) {
        sample.stop(Timer.builder("affiliate.postbacks")
                .tag("resultat", resultat.name().toLowerCase(Locale.ROOT))
                .tag("raison", raison.name())
                .publishPercentileHistogram()
                .register(registry));
    }

    public void recordPostbackRateLimited() {
        Counter.builder("affiliate.postbacks.limites")
                .register(registry)
                .increment();
    }

    public void recordCommission(CommissionModele modele) {
        Counter.builder("affiliate.commissions")
                .tag("modele", modele.name())
                .register(registry)
                .increment();
    }

    public void recordCommissionDecision(CommissionDecision decision) {
        Counter.builder("affiliate.commissions.decisions")
                .tag("decision", decision.name().toLowerCase(Locale.ROOT))
                .register(registry)
                .increment();
    }

    public void recordCampaignPause(CampaignPauseCause cause) {
        Counter.builder("affiliate.campagnes.pauses")
                .tag("cause", cause.name().toLowerCase(Locale.ROOT))
                .register(registry)
                .increment();
    }
}
