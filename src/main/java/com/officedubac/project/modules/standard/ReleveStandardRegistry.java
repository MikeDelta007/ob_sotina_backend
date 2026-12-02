package com.officedubac.project.modules.standard;

import com.officedubac.project.modules.A1.model.MatieresA1;
import com.officedubac.project.modules.A1.model.RelevNoteA1;
import com.officedubac.project.modules.A2.model.MatieresA2;
import com.officedubac.project.modules.A2.model.RelevNoteA2;
import com.officedubac.project.modules.A3.model.MatieresA3;
import com.officedubac.project.modules.A3.model.RelevNoteA3;
import com.officedubac.project.modules.A4.model.MatieresA4;
import com.officedubac.project.modules.A4.model.RelevNoteA4;
import com.officedubac.project.modules.B.model.MatieresB;
import com.officedubac.project.modules.B.model.RelevNoteB;
import com.officedubac.project.modules.D.model.MatieresD;
import com.officedubac.project.modules.D.model.RelevNoteD;
import com.officedubac.project.modules.E.model.MatieresE;
import com.officedubac.project.modules.E.model.RelevNoteE;
import com.officedubac.project.modules.F1.model.MatieresF1;
import com.officedubac.project.modules.F1.model.RelevNoteF1;
import com.officedubac.project.modules.F7.model.MatieresF7;
import com.officedubac.project.modules.F7.model.RelevNoteF7;
import com.officedubac.project.modules.G.model.MatieresG;
import com.officedubac.project.modules.G.model.RelevNoteG;
import com.officedubac.project.modules.G1.model.MatieresG1;
import com.officedubac.project.modules.G1.model.RelevNoteG1;
import com.officedubac.project.modules.G2.model.MatieresG2;
import com.officedubac.project.modules.G2.model.RelevNoteG2;
import com.officedubac.project.modules.L1A.model.MatieresL1A;
import com.officedubac.project.modules.L1A.model.RelevNoteL1A;
import com.officedubac.project.modules.L1B.model.MatieresL1B;
import com.officedubac.project.modules.L1B.model.RelevNoteL1B;
import com.officedubac.project.modules.L2.model.MatieresL2;
import com.officedubac.project.modules.L2.model.RelevNoteL2;
import com.officedubac.project.modules.Lprime1.model.MatieresLPrime1;
import com.officedubac.project.modules.Lprime1.model.RelevNoteLPrime1;
import com.officedubac.project.modules.S1.model.MatieresS1;
import com.officedubac.project.modules.S1.model.RelevNoteS1;
import com.officedubac.project.modules.S2.model.MatieresS2;
import com.officedubac.project.modules.S2.model.RelevNoteS2;
import com.officedubac.project.modules.S3.model.MatieresS3;
import com.officedubac.project.modules.S3.model.RelevNoteS3;
import com.officedubac.project.modules.S4.model.MatieresS4;
import com.officedubac.project.modules.S4.model.RelevNoteS4;
import com.officedubac.project.modules.S5.model.MatieresS5;
import com.officedubac.project.modules.S5.model.RelevNoteS5;
import com.officedubac.project.modules.T1.model.MatieresT1;
import com.officedubac.project.modules.T1.model.RelevNoteT1;
import com.officedubac.project.modules.T2.model.MatieresT2;
import com.officedubac.project.modules.T2.model.RelevNoteT2;
import com.officedubac.project.modules.a1deuxiemepartie.model.MatieresA1DeuxiemePartie;
import com.officedubac.project.modules.a1deuxiemepartie.model.ReleveA1DeuxiemePartie;
import com.officedubac.project.modules.a2deuxiemepartie.model.MatieresA2DeuxiemePartie;
import com.officedubac.project.modules.a2deuxiemepartie.model.ReleveA2DeuxiemePartie;
import com.officedubac.project.modules.a3deuxiemepartie.model.MatieresA3DeuxiemePartie;
import com.officedubac.project.modules.a3deuxiemepartie.model.ReleveA3DeuxiemePartie;
import com.officedubac.project.modules.c2emepartie.model.MatieresC2emePartie;
import com.officedubac.project.modules.c2emepartie.model.ReleveC2emePartie;
import com.officedubac.project.modules.ddeuxiemepartie.model.MatieresDDeuxiemePartie;
import com.officedubac.project.modules.ddeuxiemepartie.model.ReleveDDeuxiemePartie;
import com.officedubac.project.modules.f1deuxiemepartie.model.MatieresF1DeuxiemePartie;
import com.officedubac.project.modules.f1deuxiemepartie.model.ReleveF1DeuxiemePartie;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Les 29 séries de relevés de notes (bottins), pour le PDF standard : pour chaque clé de série
 * (la même que côté frontend, ex. "a1", "c-2eme-partie"), la classe du relevé (document Mongo),
 * la classe de ses matières (libellés, coefficients, barèmes) et le libellé de la série.
 */
public final class ReleveStandardRegistry {

    public record Serie(String key, String libelle, Class<?> entite, Class<?> matieres) { }

    private static final Map<String, Serie> SERIES = new LinkedHashMap<>();

    private static void ajouter(String key, String libelle, Class<?> entite, Class<?> matieres) {
        SERIES.put(key, new Serie(key, libelle, entite, matieres));
    }

    static {
        // Séries 1er / 2ème groupe d'épreuves
        ajouter("a1", "A1", RelevNoteA1.class, MatieresA1.class);
        ajouter("a2", "A2", RelevNoteA2.class, MatieresA2.class);
        ajouter("a3", "A3", RelevNoteA3.class, MatieresA3.class);
        ajouter("a4", "A4", RelevNoteA4.class, MatieresA4.class);
        ajouter("b", "B", RelevNoteB.class, MatieresB.class);
        ajouter("d", "D", RelevNoteD.class, MatieresD.class);
        ajouter("e", "E", RelevNoteE.class, MatieresE.class);
        ajouter("f1", "F1", RelevNoteF1.class, MatieresF1.class);
        ajouter("f7", "F7", RelevNoteF7.class, MatieresF7.class);
        ajouter("g", "G", RelevNoteG.class, MatieresG.class);
        ajouter("g1", "G1", RelevNoteG1.class, MatieresG1.class);
        ajouter("g2", "G2", RelevNoteG2.class, MatieresG2.class);
        ajouter("lprime1", "L'1", RelevNoteLPrime1.class, MatieresLPrime1.class);
        ajouter("l1a", "L1A", RelevNoteL1A.class, MatieresL1A.class);
        ajouter("l1b", "L1B", RelevNoteL1B.class, MatieresL1B.class);
        ajouter("l2", "L2", RelevNoteL2.class, MatieresL2.class);
        ajouter("s1", "S1", RelevNoteS1.class, MatieresS1.class);
        ajouter("s2", "S2", RelevNoteS2.class, MatieresS2.class);
        ajouter("s3", "S3", RelevNoteS3.class, MatieresS3.class);
        ajouter("s4", "S4", RelevNoteS4.class, MatieresS4.class);
        ajouter("s5", "S5", RelevNoteS5.class, MatieresS5.class);
        ajouter("t1", "T1", RelevNoteT1.class, MatieresT1.class);
        ajouter("t2", "T2", RelevNoteT2.class, MatieresT2.class);
        // Séries « 2ème partie » (épreuves écrites / orales)
        ajouter("a1-2eme-partie", "A1 — 2ème partie", ReleveA1DeuxiemePartie.class, MatieresA1DeuxiemePartie.class);
        ajouter("a2-2eme-partie", "A2 — 2ème partie", ReleveA2DeuxiemePartie.class, MatieresA2DeuxiemePartie.class);
        ajouter("a3-2eme-partie", "A3 — 2ème partie", ReleveA3DeuxiemePartie.class, MatieresA3DeuxiemePartie.class);
        ajouter("c-2eme-partie", "C — 2ème partie", ReleveC2emePartie.class, MatieresC2emePartie.class);
        ajouter("d-2eme-partie", "D — 2ème partie", ReleveDDeuxiemePartie.class, MatieresDDeuxiemePartie.class);
        ajouter("f1-2eme-partie", "F1 — 2ème partie", ReleveF1DeuxiemePartie.class, MatieresF1DeuxiemePartie.class);
    }

    private ReleveStandardRegistry() { }

    public static Optional<Serie> trouver(String key) {
        return Optional.ofNullable(key == null ? null : SERIES.get(key.trim().toLowerCase()));
    }
}
