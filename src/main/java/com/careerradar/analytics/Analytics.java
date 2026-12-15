package com.careerradar.analytics;

import java.math.BigDecimal;
import java.util.List;

/**
 * Aggregated figures for the dashboard. Everything comes from stored data: salary figures
 * only from offers that publish one (salario_explicito), nothing estimated.
 */
public record Analytics(
        long totalOffers,
        List<Count> byState,
        Salaries salaries,
        List<Count> contracts,
        List<Count> workdays,
        List<Count> weeklyHours,
        List<Count> levels,
        List<Count> callProbability,
        List<Technology> technologies,
        List<Count> funnel,
        List<Rate> byCompany,
        List<Rate> byProfile) {

    /** A category and how many offers fall in it. */
    public record Count(String key, long n) {
    }

    /**
     * @param published   offers that publish a salary
     * @param hidden      offers without salary
     * @param avgMin      average salario_min (gross per year) of the published ones
     * @param avgMax      average salario_max
     * @param lowest      lowest published salario_min
     * @param highest     highest published salario_max
     * @param ranges      distribution of the midpoint (min+max)/2 in bands
     * @param byProfile   the same per category
     * @param monthly     how many were published as monthly (annualised x 12)
     */
    public record Salaries(long published, long hidden, BigDecimal avgMin, BigDecimal avgMax, BigDecimal lowest,
            BigDecimal highest, List<Count> ranges, List<ProfileSalary> byProfile, long monthly) {
    }

    public record ProfileSalary(String profile, long offers, long published, BigDecimal avgMin, BigDecimal avgMax) {
    }

    /** A technology asked for in n offers; inYourStack if it is in the candidate profile. */
    public record Technology(String name, long n, boolean inYourStack) {
    }

    /**
     * Progress per company or per category, counting the highest stage each offer reached
     * (from the state history, not only the current state). Only offers you applied to.
     */
    public record Rate(String key, long applied, long advanced, long offers, long hired, BigDecimal advanceRate,
            BigDecimal hireRate) {
    }
}
