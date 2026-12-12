package io.github.auticad.retailapi.ai;

/** Dove va una domanda: ai dati di vendita, ai documenti, a entrambi, oppure fuori ambito (rifiuto senza altre chiamate al modello). */
public enum Route {
    DATA, POLICY, BOTH, OUT_OF_SCOPE
}
