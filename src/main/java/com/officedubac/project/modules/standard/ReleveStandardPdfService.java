package com.officedubac.project.modules.standard;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lowagie.text.*;
import com.lowagie.text.pdf.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;

/**
 * PDF standard d'un relevé de notes, commun aux 29 séries (bottins) — remplace les gabarits
 * scannés propres à chaque série. Le relevé est lu sous sa forme JSON (identique pour toutes
 * les séries) et la mise en page découle de son contenu et des matières de la série :
 * identité du candidat, un tableau par groupe d'épreuves listant TOUTES les matières de la
 * série (même non notées), épreuves orales de contrôle, épreuves facultatives, éducation
 * physique, totaux avec barèmes, décisions du jury et délibération.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReleveStandardPdfService {

    private final MongoTemplate mongoTemplate;
    private final ObjectMapper objectMapper;

    private static final DateTimeFormatter DATE_FR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Color BLEU = new Color(21, 101, 192);
    private static final Color BLEU_CLAIR = new Color(232, 241, 253);
    private static final Color GRIS_ENTETE = new Color(241, 245, 249);
    private static final Color GRIS_BORD = new Color(203, 213, 225);
    private static final Color GRIS_TEXTE = new Color(100, 116, 139);

    private static final Font F_TITRE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 15, BLEU);
    private static final Font F_SOUS_TITRE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11);
    private static final Font F_SECTION = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, Color.WHITE);
    private static final Font F_ENTETE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8.5f, new Color(51, 65, 85));
    private static final Font F_TEXTE = FontFactory.getFont(FontFactory.HELVETICA, 8.5f);
    private static final Font F_TEXTE_GRAS = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8.5f);
    private static final Font F_LIBELLE = FontFactory.getFont(FontFactory.HELVETICA, 8.5f, GRIS_TEXTE);
    private static final Font F_INSTITUTION = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9);
    private static final Font F_DEVISE = FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 8);
    private static final Font F_PIED = FontFactory.getFont(FontFactory.HELVETICA, 7.5f, GRIS_TEXTE);

    /**
     * Groupes de notes : champ du relevé, liste de matières de la série, titre, champ du total.
     * Le PDF ne calcule rien : il recopie uniquement les valeurs enregistrées dans le relevé
     * (notes, points, totaux) — pas de barème, ni de somme.
     */
    private record Groupe(String champNotes, String listeMatieres, String titre, String champTotal) { }

    private static final List<Groupe> GROUPES = List.of(
            new Groupe("notesPremierGroupe", "PREMIER_GROUPE", "1er groupe d'épreuves", "totalPremierGroupe"),
            new Groupe("notesDeuxiemeGroupe", "DEUXIEME_GROUPE", "2ème groupe d'épreuves", null),
            new Groupe("notesEcrites", "EPREUVES_ECRITES", "Épreuves écrites", "totalEcrit"),
            new Groupe("notesOrales", "EPREUVES_ORALES", "Épreuves orales", "totalOral")
    );

    /** Matière d'une série (libellé, coefficient), lue par réflexion dans sa classe MatieresXX. */
    private record InfoMatiere(String code, String libelle, Integer coefficient) { }

    // ════════════════════════════════════════════════════════════════════════

    public Optional<byte[]> generer(String serieKey, String id) {
        ReleveStandardRegistry.Serie serie = ReleveStandardRegistry.trouver(serieKey)
                .orElseThrow(() -> new IllegalArgumentException("Série inconnue : " + serieKey));
        Object entite = mongoTemplate.findById(id, serie.entite());
        if (entite == null) return Optional.empty();
        Map<String, Object> releve = objectMapper.convertValue(entite, new TypeReference<LinkedHashMap<String, Object>>() { });
        return Optional.of(construire(serie, releve));
    }

    private byte[] construire(ReleveStandardRegistry.Serie serie, Map<String, Object> r) {
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            Document doc = new Document(PageSize.A4, 36, 36, 32, 40);
            PdfWriter writer = PdfWriter.getInstance(doc, baos);
            writer.setPageEvent(new PiedDePage());
            doc.open();

            enTete(doc);
            titre(doc, serie, r);
            identite(doc, map(r.get("candidat")));

            for (Groupe g : GROUPES) {
                if (!r.containsKey(g.champNotes())) continue;
                tableauNotes(doc, serie, r, g);
            }
            oralesControle(doc, liste(r.get("epreuvesOralesControle")));
            // Blocs courts deux par deux pour que le relevé tienne sur une page.
            cote(doc, facultatives(liste(r.get("epreuvesFacultatives"))), educationPhysique(map(r.get("educationPhysique"))));
            cote(doc, totaux(r), decisions(r));
            deliberation(doc, r);

            doc.close();
            return baos.toByteArray();
        } catch (DocumentException e) {
            throw new IllegalStateException("Erreur lors de la génération du relevé PDF", e);
        }
    }

    // ── En-tête institutionnel ────────────────────────────────────────────────
    private void enTete(Document doc) throws DocumentException {
        PdfPTable t = new PdfPTable(new float[]{45f, 10f, 45f});
        t.setWidthPercentage(100);

        PdfPCell gauche = celluleVide();
        gauche.addElement(centre(new Paragraph("UNIVERSITÉ CHEIKH ANTA DIOP DE DAKAR", F_INSTITUTION)));
        Image ucad = image("images/logo-UCAD.png", 36f);
        if (ucad != null) gauche.addElement(ucad);
        gauche.addElement(centre(new Paragraph("OFFICE DU BACCALAURÉAT", F_INSTITUTION)));
        t.addCell(gauche);

        t.addCell(celluleVide());

        PdfPCell droite = celluleVide();
        droite.addElement(centre(new Paragraph("RÉPUBLIQUE DU SÉNÉGAL", F_INSTITUTION)));
        droite.addElement(centre(new Paragraph("Un Peuple – Un But – Une Foi", F_DEVISE)));
        Image sn = image("images/logo-sn.png", 30f);
        if (sn != null) droite.addElement(sn);
        t.addCell(droite);

        doc.add(t);
    }

    private void titre(Document doc, ReleveStandardRegistry.Serie serie, Map<String, Object> r) throws DocumentException {
        Paragraph titre = centre(new Paragraph("RELEVÉ DE NOTES DU BACCALAURÉAT", F_TITRE));
        titre.setSpacingBefore(8f);
        doc.add(titre);
        doc.add(centre(new Paragraph("Série " + serie.libelle(), F_SOUS_TITRE)));

        List<String> infos = new ArrayList<>();
        Object session = r.get("session");
        if (session != null) infos.add("Session " + ("REMPLACEMENT".equals(session) ? "de remplacement" : "normale"));
        if (r.get("annee") != null) infos.add("Année " + r.get("annee"));
        if (texte(r.get("juryNumero")) != null) infos.add("Jury n° " + texte(r.get("juryNumero")));
        if (!infos.isEmpty()) {
            Paragraph p = centre(new Paragraph(String.join("   •   ", infos), F_TEXTE));
            p.setSpacingAfter(8f);
            doc.add(p);
        } else {
            doc.add(espace(6f));
        }
    }

    // ── Identité du candidat ──────────────────────────────────────────────────
    private void identite(Document doc, Map<String, Object> c) throws DocumentException {
        doc.add(bandeau("Candidat"));
        PdfPTable t = new PdfPTable(new float[]{18f, 32f, 18f, 32f});
        t.setWidthPercentage(100);
        t.setSpacingAfter(6f);
        paire(t, "Prénom(s) et nom", c.get("nomPrenom"));
        paire(t, "N° de table", c.get("numeroTable"));
        paire(t, "Né(e) le", date(c.get("dateNaissance")));
        paire(t, "à", c.get("lieuNaissance"));
        paire(t, "Nationalité", c.get("nationalite"));
        paire(t, "Nombre de fois", c.get("nombreDeFois"));
        paire(t, "Établissement", c.get("etablissement"));
        paire(t, "Indicatif", c.get("indicatif"));
        paire(t, "Options", c.get("options"));
        paire(t, "", null);
        doc.add(t);
    }

    // ── Tableau des notes d'un groupe : toutes les matières de la série ───────
    private void tableauNotes(Document doc, ReleveStandardRegistry.Serie serie, Map<String, Object> r, Groupe g) throws DocumentException {
        List<InfoMatiere> matieres = matieres(serie.matieres(), g.listeMatieres());
        Map<String, Map<String, Object>> notesParCode = new LinkedHashMap<>();
        for (Object o : liste(r.get(g.champNotes()))) {
            Map<String, Object> n = map(o);
            if (n.get("matiereCode") != null) notesParCode.put(String.valueOf(n.get("matiereCode")), n);
        }
        // Notes saisies pour un code absent de la liste de la série : affichées quand même.
        Set<String> codesConnus = new HashSet<>();
        matieres.forEach(m -> codesConnus.add(m.code()));
        List<InfoMatiere> lignes = new ArrayList<>(matieres);
        notesParCode.keySet().stream().filter(code -> !codesConnus.contains(code))
                .forEach(code -> lignes.add(new InfoMatiere(code, code, null)));
        if (lignes.isEmpty()) return;

        doc.add(bandeau(g.titre()));
        PdfPTable t = new PdfPTable(new float[]{55f, 13f, 16f, 16f});
        t.setWidthPercentage(100);
        t.setHeaderRows(1);
        entetes(t, "Épreuve", "Coef.", "Note / 20", "Points");

        // 2ème groupe : rappel du total du 1er groupe reporté.
        if ("notesDeuxiemeGroupe".equals(g.champNotes()) && r.get("reportPremierTotal") != null) {
            PdfPCell report = cellule("Report du total du 1er groupe", F_TEXTE_GRAS, Element.ALIGN_LEFT);
            report.setColspan(3);
            report.setBackgroundColor(BLEU_CLAIR);
            t.addCell(report);
            PdfPCell val = cellule(nombre(r.get("reportPremierTotal")), F_TEXTE_GRAS, Element.ALIGN_CENTER);
            val.setBackgroundColor(BLEU_CLAIR);
            t.addCell(val);
        }

        for (InfoMatiere m : lignes) {
            Map<String, Object> n = notesParCode.getOrDefault(m.code(), Map.of());
            t.addCell(cellule(m.libelle(), F_TEXTE, Element.ALIGN_LEFT));
            t.addCell(cellule(nombre(m.coefficient()), F_TEXTE, Element.ALIGN_CENTER));
            t.addCell(cellule(nombre(n.get("note")), F_TEXTE_GRAS, Element.ALIGN_CENTER));
            t.addCell(cellule(nombre(n.get("pointsObtenus")), F_TEXTE, Element.ALIGN_CENTER));
        }

        // Ligne de total du groupe (si le relevé en porte un).
        Object total = g.champTotal() == null ? null : r.get(g.champTotal());
        if (total != null) {
            PdfPCell lib = cellule("Total — " + g.titre().toLowerCase(), F_TEXTE_GRAS, Element.ALIGN_RIGHT);
            lib.setColspan(3);
            lib.setBackgroundColor(GRIS_ENTETE);
            t.addCell(lib);
            PdfPCell val = cellule(nombre(total), F_TEXTE_GRAS, Element.ALIGN_CENTER);
            val.setBackgroundColor(GRIS_ENTETE);
            t.addCell(val);
        }
        t.setSpacingAfter(6f);
        doc.add(t);
    }

    // ── Épreuves orales de contrôle ───────────────────────────────────────────
    private void oralesControle(Document doc, List<Object> epreuves) throws DocumentException {
        List<Map<String, Object>> remplies = epreuves.stream().map(this::map)
                .filter(e -> texte(e.get("matiereChoisie")) != null || e.get("nouvelleNoteSur20") != null).toList();
        if (remplies.isEmpty()) return;
        doc.add(bandeau("Épreuves orales de contrôle"));
        PdfPTable t = new PdfPTable(new float[]{34f, 10f, 15f, 14f, 13f, 14f});
        t.setWidthPercentage(100);
        entetes(t, "Matière choisie", "Coef.", "Points 1er groupe", "Nouvelle note / 20", "Points", "Différence en plus");
        for (Map<String, Object> e : remplies) {
            t.addCell(cellule(valeur(e.get("matiereChoisie")), F_TEXTE, Element.ALIGN_LEFT));
            t.addCell(cellule(nombre(e.get("coefficient")), F_TEXTE, Element.ALIGN_CENTER));
            t.addCell(cellule(nombre(e.get("rappelPointsObtenus1erGroupe")), F_TEXTE, Element.ALIGN_CENTER));
            t.addCell(cellule(nombre(e.get("nouvelleNoteSur20")), F_TEXTE_GRAS, Element.ALIGN_CENTER));
            t.addCell(cellule(nombre(e.get("pointsObtenusEpreuveControle")), F_TEXTE, Element.ALIGN_CENTER));
            t.addCell(cellule(nombre(e.get("differenceEnPlus")), F_TEXTE, Element.ALIGN_CENTER));
        }
        t.setSpacingAfter(6f);
        doc.add(t);
    }

    // ── Épreuves facultatives ─────────────────────────────────────────────────
    private PdfPTable facultatives(List<Object> epreuves) {
        List<Map<String, Object>> remplies = epreuves.stream().map(this::map)
                .filter(e -> e.get("type") != null || e.get("note") != null).toList();
        if (remplies.isEmpty()) return null;
        PdfPTable t = section("Épreuves facultatives", new float[]{44f, 24f, 32f});
        entetes(t, "Épreuve", "Note / 20", "Points au-dessus de 10");
        for (Map<String, Object> e : remplies) {
            t.addCell(cellule(libelleFacultative(e.get("type")), F_TEXTE, Element.ALIGN_LEFT));
            t.addCell(cellule(nombre(e.get("note")), F_TEXTE_GRAS, Element.ALIGN_CENTER));
            t.addCell(cellule(nombre(e.get("pointsAuDessusMoyenne")), F_TEXTE, Element.ALIGN_CENTER));
        }
        return t;
    }

    // ── Éducation physique ────────────────────────────────────────────────────
    private PdfPTable educationPhysique(Map<String, Object> eps) {
        if (eps.isEmpty() || (eps.get("note") == null && eps.get("pointsPositifs") == null && eps.get("pointsNegatifs") == null)) return null;
        PdfPTable t = section("Éducation physique et sportive", new float[]{34f, 33f, 33f});
        entetes(t, "Note / 20", "Points en plus", "Points en moins");
        t.addCell(cellule(nombre(eps.get("note")), F_TEXTE_GRAS, Element.ALIGN_CENTER));
        t.addCell(cellule(nombre(eps.get("pointsPositifs")), F_TEXTE, Element.ALIGN_CENTER));
        t.addCell(cellule(nombre(eps.get("pointsNegatifs")), F_TEXTE, Element.ALIGN_CENTER));
        return t;
    }

    // ── Totaux ────────────────────────────────────────────────────────────────
    private PdfPTable totaux(Map<String, Object> r) {
        List<Object[]> lignes = new ArrayList<>();
        if (r.get("totalProvisoire") != null) lignes.add(new Object[]{"Total provisoire", r.get("totalProvisoire")});
        if (r.get("totalDefinitif") != null) lignes.add(new Object[]{"Total définitif", r.get("totalDefinitif")});
        if (r.get("totalGeneral") != null) lignes.add(new Object[]{"Total général", r.get("totalGeneral")});
        if (lignes.isEmpty()) return null;

        PdfPTable t = section("Totaux", new float[]{60f, 40f});
        entetes(t, "", "Points");
        for (Object[] l : lignes) {
            t.addCell(cellule(String.valueOf(l[0]), F_TEXTE_GRAS, Element.ALIGN_LEFT));
            t.addCell(cellule(nombre(l[1]), F_TEXTE_GRAS, Element.ALIGN_CENTER));
        }
        return t;
    }

    // ── Décisions du jury ─────────────────────────────────────────────────────
    private PdfPTable decisions(Map<String, Object> r) {
        List<Object[]> lignes = new ArrayList<>();
        if (r.containsKey("decisionPremierGroupe") || r.containsKey("mentionPremierGroupe"))
            lignes.add(new Object[]{"1er groupe", r.get("decisionPremierGroupe"), r.get("mentionPremierGroupe"), r.get("dateDeliberationPremierGroupe")});
        if (r.containsKey("decisionDeuxiemeGroupe") || r.containsKey("mentionDeuxiemeGroupe"))
            lignes.add(new Object[]{"2ème groupe", r.get("decisionDeuxiemeGroupe"), r.get("mentionDeuxiemeGroupe"), r.get("dateDeliberationDeuxiemeGroupe")});
        if (r.containsKey("decision") || r.containsKey("mention"))
            lignes.add(new Object[]{"Jury", r.get("decision"), r.get("mention"), r.get("dateDeliberation")});
        if (lignes.isEmpty()) return null;

        PdfPTable t = section("Décisions du jury", new float[]{26f, 32f, 21f, 21f});
        entetes(t, "", "Décision", "Mention", "Délibéré le");
        for (Object[] l : lignes) {
            t.addCell(cellule(String.valueOf(l[0]), F_TEXTE_GRAS, Element.ALIGN_LEFT));
            t.addCell(cellule(libelleDecision(l[1]), F_TEXTE_GRAS, Element.ALIGN_CENTER));
            t.addCell(cellule(libelleMention(l[2]), F_TEXTE, Element.ALIGN_CENTER));
            t.addCell(cellule(date(l[3]), F_TEXTE, Element.ALIGN_CENTER));
        }
        return t;
    }

    /** Deux blocs côte à côte (l'un ou l'autre peut manquer : l'autre prend alors toute la largeur). */
    private void cote(Document doc, PdfPTable gauche, PdfPTable droite) throws DocumentException {
        if (gauche == null && droite == null) return;
        if (gauche == null || droite == null) {
            PdfPTable seul = gauche != null ? gauche : droite;
            seul.setSpacingAfter(6f);
            doc.add(seul);
            return;
        }
        PdfPTable t = new PdfPTable(new float[]{50f, 50f});
        t.setWidthPercentage(100);
        t.setSpacingAfter(6f);
        PdfPCell g = celluleVide();
        g.setPaddingRight(4f);
        g.addElement(gauche);
        PdfPCell d = celluleVide();
        d.setPaddingLeft(4f);
        d.addElement(droite);
        t.addCell(g);
        t.addCell(d);
        doc.add(t);
    }

    /** Tableau d'une section : première ligne = bandeau bleu sur toute la largeur. */
    private PdfPTable section(String titre, float[] largeurs) {
        PdfPTable t = new PdfPTable(largeurs);
        t.setWidthPercentage(100);
        PdfPCell c = new PdfPCell(new Phrase(titre.toUpperCase(Locale.FRENCH), F_SECTION));
        c.setColspan(largeurs.length);
        c.setBackgroundColor(BLEU);
        c.setBorder(Rectangle.NO_BORDER);
        c.setPadding(3.5f);
        c.setPaddingLeft(6f);
        t.addCell(c);
        return t;
    }

    // ── Délibération et signature ─────────────────────────────────────────────
    private void deliberation(Document doc, Map<String, Object> r) throws DocumentException {
        PdfPTable t = new PdfPTable(new float[]{50f, 50f});
        t.setWidthPercentage(100);
        t.setKeepTogether(true);

        PdfPCell gauche = celluleVide();
        String lieu = texte(r.get("lieuDeliberation"));
        if (lieu != null) {
            Paragraph p = new Paragraph();
            p.add(new Chunk("Lieu de délibération : ", F_LIBELLE));
            p.add(new Chunk(lieu, F_TEXTE_GRAS));
            gauche.addElement(p);
        }
        t.addCell(gauche);

        PdfPCell droite = celluleVide();
        droite.addElement(centre(new Paragraph("Le Président du jury", F_TEXTE_GRAS)));
        droite.addElement(espace(28f));
        String president = texte(r.get("presidentJury"));
        droite.addElement(centre(new Paragraph(president != null ? president : " ", F_TEXTE)));
        t.addCell(droite);

        doc.add(t);
    }

    // ════════════════════════════════════════════════════════════════════════
    // Matières de la série (réflexion sur la classe MatieresXX)
    // ════════════════════════════════════════════════════════════════════════

    private List<InfoMatiere> matieres(Class<?> classeMatieres, String nomListe) {
        try {
            Field f = classeMatieres.getField(nomListe);
            if (!Modifier.isStatic(f.getModifiers())) return List.of();
            Object valeur = f.get(null);
            if (!(valeur instanceof Collection<?> collection)) return List.of();
            List<InfoMatiere> resultat = new ArrayList<>();
            for (Object m : collection) {
                String code = String.valueOf(appeler(m, "getCode"));
                Object libelle = appeler(m, "getLibelle");
                Integer coef = entier(appeler(m, "getCoefficient"));
                resultat.add(new InfoMatiere(code, libelle != null ? String.valueOf(libelle) : code, coef));
            }
            return resultat;
        } catch (NoSuchFieldException e) {
            return List.of();
        } catch (Exception e) {
            log.warn("Lecture des matières {}.{} impossible", classeMatieres.getSimpleName(), nomListe, e);
            return List.of();
        }
    }


    private Object appeler(Object cible, String methode) {
        try {
            Method m = cible.getClass().getMethod(methode);
            return m.invoke(cible);
        } catch (Exception e) {
            return null;
        }
    }

    // ════════════════════════════════════════════════════════════════════════
    // Mise en forme
    // ════════════════════════════════════════════════════════════════════════

    private PdfPTable bandeau(String titre) {
        PdfPTable t = new PdfPTable(1);
        t.setWidthPercentage(100);
        PdfPCell c = new PdfPCell(new Phrase(titre.toUpperCase(Locale.FRENCH), F_SECTION));
        c.setBackgroundColor(BLEU);
        c.setBorder(Rectangle.NO_BORDER);
        c.setPadding(3.5f);
        c.setPaddingLeft(6f);
        t.addCell(c);
        return t;
    }

    private void entetes(PdfPTable t, String... titres) {
        for (String titre : titres) {
            PdfPCell c = cellule(titre, F_ENTETE, Element.ALIGN_CENTER);
            c.setBackgroundColor(GRIS_ENTETE);
            t.addCell(c);
        }
    }

    private void paire(PdfPTable t, String libelle, Object valeur) {
        PdfPCell l = cellule(libelle, F_LIBELLE, Element.ALIGN_LEFT);
        l.setBackgroundColor(GRIS_ENTETE);
        t.addCell(l);
        t.addCell(cellule(libelle.isEmpty() ? "" : valeur(valeur), F_TEXTE_GRAS, Element.ALIGN_LEFT));
    }

    private PdfPCell cellule(String texte, Font font, int alignement) {
        PdfPCell c = new PdfPCell(new Phrase(texte == null ? "" : texte, font));
        c.setHorizontalAlignment(alignement);
        c.setVerticalAlignment(Element.ALIGN_MIDDLE);
        c.setBorderColor(GRIS_BORD);
        c.setBorderWidth(0.5f);
        c.setPadding(3f);
        c.setPaddingBottom(4f);
        return c;
    }

    private PdfPCell celluleVide() {
        PdfPCell c = new PdfPCell();
        c.setBorder(Rectangle.NO_BORDER);
        return c;
    }

    private Paragraph centre(Paragraph p) {
        p.setAlignment(Element.ALIGN_CENTER);
        return p;
    }

    private Paragraph espace(float hauteur) {
        Paragraph p = new Paragraph(" ", F_TEXTE);
        p.setLeading(hauteur);
        return p;
    }

    private Image image(String chemin, float taille) {
        try {
            ClassPathResource res = new ClassPathResource(chemin);
            if (!res.exists()) return null;
            Image img = Image.getInstance(res.getInputStream().readAllBytes());
            img.scaleToFit(taille, taille);
            img.setAlignment(Image.ALIGN_CENTER);
            img.setSpacingBefore(5f);
            img.setSpacingAfter(3f);
            return img;
        } catch (Exception e) {
            log.warn("Image {} non chargée", chemin, e);
            return null;
        }
    }

    // ── Valeurs ───────────────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    private Map<String, Object> map(Object o) {
        return o instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    }

    @SuppressWarnings("unchecked")
    private List<Object> liste(Object o) {
        return o instanceof List<?> l ? (List<Object>) l : List.of();
    }

    private String texte(Object o) {
        if (o == null) return null;
        String s = String.valueOf(o).trim();
        return s.isEmpty() ? null : s;
    }

    private String valeur(Object o) {
        String s = texte(o);
        return s == null ? "—" : s;
    }

    private String nombre(Object o) {
        if (o == null) return "—";
        if (o instanceof Number n) {
            double d = n.doubleValue();
            return d == Math.rint(d) ? String.valueOf((long) d) : String.format(Locale.FRENCH, "%.2f", d);
        }
        return valeur(o);
    }

    private Integer entier(Object o) {
        return o instanceof Number n ? n.intValue() : null;
    }

    private String date(Object o) {
        String s = texte(o);
        if (s == null) return "—";
        try {
            return LocalDate.parse(s.length() > 10 ? s.substring(0, 10) : s).format(DATE_FR);
        } catch (Exception e) {
            return s;
        }
    }

    private String libelleDecision(Object o) {
        if (o == null) return "—";
        return switch (String.valueOf(o)) {
            case "ADMIS" -> "Admis(e)";
            case "AUTORISE_SECOND_GROUPE" -> "Autorisé(e) au second groupe";
            case "AJOURNE" -> "Ajourné(e)";
            case "DEUXIEME_SESSION" -> "Deuxième session";
            default -> humaniser(String.valueOf(o));
        };
    }

    private String libelleMention(Object o) {
        if (o == null || "AUCUNE".equals(o)) return "—";
        return switch (String.valueOf(o)) {
            case "PASSABLE" -> "Passable";
            case "ASSEZ_BIEN" -> "Assez bien";
            case "BIEN" -> "Bien";
            case "TRES_BIEN" -> "Très bien";
            default -> humaniser(String.valueOf(o));
        };
    }

    private String libelleFacultative(Object o) {
        if (o == null) return "—";
        return switch (String.valueOf(o)) {
            case "LANGUE" -> "Langue";
            case "DESSIN" -> "Dessin";
            case "MUSIQUE" -> "Musique";
            case "COUTURE" -> "Couture";
            default -> humaniser(String.valueOf(o));
        };
    }

    private String humaniser(String code) {
        String s = code.replace('_', ' ').toLowerCase(Locale.FRENCH);
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** Pied de page : date d'édition et numéro de page. */
    private static class PiedDePage extends PdfPageEventHelper {
        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            PdfContentByte cb = writer.getDirectContent();
            String gauche = "Office du Baccalauréat — relevé édité le " + LocalDate.now().format(DATE_FR);
            ColumnText.showTextAligned(cb, Element.ALIGN_LEFT, new Phrase(gauche, F_PIED),
                    document.left(), document.bottom() - 18, 0);
            ColumnText.showTextAligned(cb, Element.ALIGN_RIGHT, new Phrase("Page " + writer.getPageNumber(), F_PIED),
                    document.right(), document.bottom() - 18, 0);
        }
    }
}
