package io.github.auticad.retailapi.rag;

/**
 * Un frammento di documento: l'unità che si converte in vettore, si conserva e si recupera.
 *
 * @param source nome del documento da cui viene (è la fonte che la risposta deve citare)
 * @param index  posizione del frammento nel documento, a partire da 0
 * @param title  titolo della sezione, ripetuto nel frammento perché da solo «sconto del 10%» non dice di che cosa si parla
 * @param text   il testo del frammento, senza il titolo
 */
public record Chunk(String source, int index, String title, String text) {

    public Chunk {
        if (source == null || source.isBlank() || title == null || text == null || text.isBlank()) {
            throw new IllegalArgumentException("un frammento ha bisogno di fonte e testo");
        }
        if (index < 0) {
            throw new IllegalArgumentException("indice negativo: " + index);
        }
    }

    /** Il testo che si invia al modello di embedding: titolo e corpo insieme. */
    public String embeddingText() {
        return title.isBlank() ? text : title + "\n" + text;
    }
}
