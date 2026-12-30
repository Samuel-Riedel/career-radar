package com.careerradar.dominio;

/**
 * Kind of job, read from the offer's title when the queue is filtered (nothing is stored). It cuts across the
 * categories: a "KYC Analyst" can be saved as MOD_OPS, BACK_OFFICE or EXPLORAR and still shows up under KYC.
 * An offer can belong to several groups, or to none.
 */
public enum JobGroup {
    TRUST_SAFETY("trust (and |y )?safety|safety analyst|integrity analyst"),
    OSINT("osint|open source intelligence|(threat|crime) intelligence|analista de inteligencia"),
    CONTENT("content (quality|operations|moderation|moderators?|review|reviewer|analyst|policy)|moderador(a|es|as)?|moderacion"
            + "|moderacio|(analista|revisor|revisora|calidad|operaciones|moderar) de contenidos?|community operations"),
    FRAUD("fraud|fraude|frau|antifraud|antifraude|fincrime|financial crime"),
    KYC("kyc|kycb|kyb|aml|know your customer|due diligence|blanqueo"),
    SUPPORT("help ?desk|service desk|(technical|tech|it|applications?) support|support (engineer|technician)"
            + "|soporte (tecnico|informatico|it|aplicaciones|aplicativo|(de|a) aplicaciones)"
            + "|tecnic[oa]?( a)? (de )?(soporte|helpdesk|informatic[oa]?)|suport (tecnic|informatic|it)"),
    QA("qa|testers?|testing|test (engineer|analyst)|quality assurance"),
    OFFICE("back ?office|operations assistant|administrativ[oa]s?|administrati(u|va)|(administrative|office) assistant|data entry"),
    BACKEND("java|spring|back ?end"),
    JUNIOR_DEV("dam|daw|(programador|programadora|desarrollador|desarrolladora|developer) ([a-z0-9+#]+ )*junior"
            + "|junior ([a-z0-9+#]+ )*(programador|programadora|desarrollador|desarrolladora|developer)"
            + "|(practicas|practiques|becari[oa]?|trainee|intern) ([a-z0-9+#]+ )*"
            + "(programacion|programador|desarrollo|desarrollador|developer|software|informatica)");

    /** PostgreSQL regular expression for a title in lower case, without accents, only words, with a space on each side. */
    public final String titlePattern;

    JobGroup(String phrases) {
        this.titlePattern = " (" + phrases + ") ";
    }
}
