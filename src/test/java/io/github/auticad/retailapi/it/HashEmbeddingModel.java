package io.github.auticad.retailapi.it;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Embedding deterministico da 1536 dimensioni (sacco di parole con hashing): testi con parole in comune hanno coseno alto. Nessuna rete. */
class HashEmbeddingModel implements EmbeddingModel {

    private static final Pattern WORD = Pattern.compile("[a-zàèéìòù0-9]{3,}");

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        List<Embedding> out = new ArrayList<>();
        int i = 0;
        for (String text : request.getInstructions()) {
            out.add(new Embedding(embed(text), i++));
        }
        return new EmbeddingResponse(out);
    }

    @Override
    public float[] embed(Document document) {
        return embed(document.getText());
    }

    @Override
    public int dimensions() {
        return 1536;
    }

    @Override
    public float[] embed(String text) {
        float[] v = new float[1536];
        Matcher m = WORD.matcher(text.toLowerCase());
        while (m.find()) {
            v[Math.floorMod(m.group().hashCode(), 1536)] += 1f;
        }
        double norm = 0;
        for (float x : v) {
            norm += x * x;
        }
        norm = Math.sqrt(norm == 0 ? 1 : norm);
        for (int k = 0; k < v.length; k++) {
            v[k] /= (float) norm;
        }
        return v;
    }
}
