import { IconMicrophone, IconShieldCheck, IconTarget } from '@tabler/icons-react';

export default function Info() {
  return (
    <div className="row row-cards">
      <div className="col-lg-8">
        <div className="card">
          <div className="card-header"><h3 className="card-title">Che cos'è</h3></div>
          <div className="card-body">
            <p>
              Retail Insight è l'applicazione completata della guida G del corso Java e AI: un back-end Spring Boot con Spring AI,
              un database PostgreSQL con pgvector e questa interfaccia React con Tabler. Le 21 voci del menu della console della
              guida F sono diventate funzioni web e ne sono state aggiunte otto: calcolatrice commerciale, bacheca, soglia di riordino,
              registro attività, briefing del giorno, anomalie nelle vendite, ricerca nei documenti e bozza di avviso.
            </p>
            <p className="mb-0">
              I dati sono di prova (cinque negozi in Brianza, tre anni di vendite generati in modo pseudo-casuale) e il progetto è un esercizio didattico:
              non va usato con dati reali di clienti.
            </p>
          </div>
        </div>
        <div className="card mt-3">
          <div className="card-header"><h3 className="card-title d-flex align-items-center gap-2"><IconTarget size={18} /> Che cosa può fare il chatbot</h3></div>
          <div className="card-body">
            <ul className="mb-0">
              <li>Risponde solo a domande sui <b>dati di vendita</b> nel database e sui <b>documenti aziendali indicizzati</b>.</li>
              <li>Non naviga sul web e non ha strumenti verso l'esterno: legge il database con un utente a sola lettura.</li>
              <li>Le domande fuori ambito vengono rifiutate prima di arrivare a qualunque strumento.</li>
              <li>Ogni cifra della risposta viene confrontata con quelle restituite dagli strumenti; se non torna, la risposta è segnalata.</li>
              <li>Massimo <b>20 domande al giorno</b> per utente (il contatore riparte a mezzanotte, ora italiana).</li>
            </ul>
          </div>
        </div>
      </div>
      <div className="col-lg-4">
        <div className="card">
          <div className="card-header"><h3 className="card-title d-flex align-items-center gap-2"><IconMicrophone size={18} /> Assistente vocale</h3></div>
          <div className="card-body">
            <p>Usa la Web Speech API del browser: gratuita e senza chiave. Funziona meglio con Chrome ed Edge.</p>
            <div className="alert alert-warning mb-0">
              In Chrome la dettatura invia l'audio ai server del produttore del browser. Non dettare dati personali o riservati.
              La lettura delle risposte avviene sul tuo computer, con le voci di sistema.
            </div>
          </div>
        </div>
        <div className="card mt-3">
          <div className="card-header"><h3 className="card-title d-flex align-items-center gap-2"><IconShieldCheck size={18} /> Sicurezza</h3></div>
          <div className="card-body">
            <ul className="mb-0">
              <li>Password salvate come hash BCrypt, mai in chiaro.</li>
              <li>Sessione in cookie HttpOnly e protezione CSRF.</li>
              <li>Blocco dell'account dopo 5 tentativi falliti.</li>
              <li>Le chiavi (OpenAI, database) stanno solo nel file .env del server.</li>
            </ul>
          </div>
        </div>
      </div>
    </div>
  );
}
