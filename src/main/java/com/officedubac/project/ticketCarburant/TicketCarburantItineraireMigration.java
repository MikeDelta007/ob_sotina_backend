package com.officedubac.project.ticketCarburant;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import java.util.List;

// Migration : avant le passage de la ville d'arrivée unique à un itinéraire multi-villes, chaque
// demande stockait villeArriveeId/villeArriveeNom (un seul champ). Ces champs ne sont plus
// mappés par TicketCarburant (remplacés par villeArriveeIds/villeArriveeNoms, des listes) — sans
// cette migration, les demandes déjà en base gardent ces listes vides côté application et font
// planter l'affichage front (.join() sur une valeur manquante). Convertit chaque ancien champ
// unique en liste à un seul élément — idempotent, sans effet une fois toutes les demandes migrées.
@Slf4j
@Component
@Order(55)
@RequiredArgsConstructor
public class TicketCarburantItineraireMigration implements CommandLineRunner {

    private final MongoTemplate mongoTemplate;

    @Override
    public void run(String... args) {
        Query query = Query.query(Criteria.where("villeArriveeIds").exists(false).and("villeArriveeId").exists(true));
        List<Document> aMigrer = mongoTemplate.find(query, Document.class, "tc_demandes");

        int migrees = 0;
        for (Document doc : aMigrer) {
            Object villeId = doc.get("villeArriveeId");
            if (villeId == null) continue;
            Object villeNom = doc.get("villeArriveeNom");

            Update update = new Update()
                    .set("villeArriveeIds", List.of(villeId))
                    .set("villeArriveeNoms", villeNom != null ? List.of(villeNom) : List.of());
            mongoTemplate.updateFirst(Query.query(Criteria.where("_id").is(doc.get("_id"))), update, "tc_demandes");
            migrees++;
        }
        if (migrees > 0) {
            log.info("🔄 {} demande(s) de carburant migrée(s) vers l'itinéraire multi-villes au démarrage", migrees);
        }
    }
}
