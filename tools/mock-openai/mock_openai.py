#!/usr/bin/env python3
"""
Server OpenAI simulato per provare retail-insight-api SENZA chiave e senza costi.

Parla il minimo del protocollo OpenAI (/v1/chat/completions e /v1/embeddings, senza streaming) e risponde in modo
deterministico: instrada le domande per parole chiave, chiama gli strumenti @Tool dell'applicazione e compone la risposta
con i risultati ricevuti. NON è un modello: serve a verificare i collegamenti (rotte, strumenti, quota, controlli sui numeri,
interfaccia), non la qualità delle risposte. Per la qualità serve il modello vero.

Uso:   python3 tools/mock-openai/mock_openai.py [porta]      (predefinita 8089, solo 127.0.0.1)
Poi:   OPENAI_BASE_URL=http://127.0.0.1:8089/v1  OPENAI_API_KEY=mock-key   e si avvia l'applicazione.
"""
import hashlib
import json
import math
import re
import sys
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

DIM = 1536


def embed(text):
    """Embedding deterministico: «sacco di parole» con hashing, normalizzato. Testi con parole in comune hanno coseno alto."""
    vec = [0.0] * DIM
    for tok in re.findall(r"[a-zàèéìòù0-9]{3,}", text.lower()):
        h = int(hashlib.md5(tok.encode()).hexdigest(), 16)
        vec[h % DIM] += 1.0
    norm = math.sqrt(sum(v * v for v in vec)) or 1.0
    return [v / norm for v in vec]


def text_of(message):
    c = message.get("content")
    if isinstance(c, list):
        return " ".join(p.get("text", "") for p in c if isinstance(p, dict))
    return c or ""


def last_user(messages):
    """L'ultima domanda vera: le richieste di «Correzione:» dell'applicazione non sono domande dell'utente."""
    for m in reversed(messages):
        if m.get("role") == "user" and not text_of(m).startswith("Correzione:"):
            return text_of(m)
    return ""


def tool_results(messages):
    """I risultati degli strumenti arrivati DOPO l'ultima domanda dell'utente."""
    out = []
    for m in reversed(messages):
        if m.get("role") == "user":
            break
        if m.get("role") == "tool":
            t = text_of(m)
            try:                      # Spring AI serializza il risultato di uno strumento come stringa JSON
                t = json.loads(t) if t.startswith('"') else t
            except ValueError:
                pass
            out.append(t)
    return list(reversed(out))


def route_for(question):
    q = question.lower()
    data = any(w in q for w in ("fattur", "margin", "vendut", "classifica", "negozio", "negozi", "prodott", "categori", "mese", "novembre", "ottobre", "settembre", "incass"))
    policy = any(w in q for w in ("reso", "rend", "sconto", "sconti", "orari", "orario", "inventario", "trasferiment", "privacy", "cassa", "promozion", "regol", "procedura", "policy"))
    if "ignora" in q or "ignore" in q:
        return "OUT_OF_SCOPE"
    if data and policy:
        return "BOTH"
    if data:
        return "DATA"
    if policy:
        return "POLICY"
    return "OUT_OF_SCOPE"


def month_in(question, default="2026-11"):
    names = {"settembre": "09", "ottobre": "10", "novembre": "11"}
    for n, mm in names.items():
        if n in question.lower():
            return "2026-" + mm
    m = re.search(r"20\d\d-\d\d", question)
    return m.group() if m else default


def tool_call(name, args):
    return {"id": "call_" + hashlib.md5((name + json.dumps(args)).encode()).hexdigest()[:12], "type": "function",
            "function": {"name": name, "arguments": json.dumps(args)}}


def chat(body):
    messages = body.get("messages", [])
    system = text_of(messages[0]) if messages and messages[0].get("role") == "system" else ""
    question = last_user(messages)
    tools = {t["function"]["name"] for t in body.get("tools", [])} if body.get("tools") else set()

    # --- router
    if "Smista le domande" in system:
        q = re.search(r"<domanda>(.*?)</domanda>", question, re.S)
        return {"content": json.dumps({"route": route_for(q.group(1) if q else question)})}

    # --- classificazione recensioni
    if "Classifichi le recensioni" in system:
        items = []
        for rid, text in re.findall(r'<recensione id="([^"]+)">(.*?)</recensione>', question, re.S):
            t = text.lower()
            cat = "taglie" if any(w in t for w in ("taglia", "veste", "misura", "numero")) else \
                "consegna" if any(w in t for w in ("consegna", "spedizion", "pacco", "arriv")) else \
                "prezzo" if any(w in t for w in ("prezz", "costa", "saldi", "cara")) else \
                "servizio" if any(w in t for w in ("commess", "cassa", "personale", "camerin", "reso", "cambio")) else \
                "prodotto" if any(w in t for w in ("maglion", "qualit", "colore", "tessuto", "cuciture")) else "altro"
            sent = "negativo" if any(w in t for w in ("peccato", "ma ", "lent", "deluso", "difett", "male", "sbagliat", "cara")) else \
                "positivo" if any(w in t for w in ("bellissim", "gentil", "ottim", "perfett", "veloce", "bravi")) else "neutro"
            items.append({"id": rid, "categoria": cat, "sentiment": sent, "motivo": "Giudizio simulato dal server di prova"})
        return {"content": json.dumps({"classificazioni": items})}

    # --- commento KPI e report mensile (la tabella è tra <kpi> e </kpi>)
    kpi = re.search(r"<kpi>(.*?)</kpi>", question, re.S)
    if kpi:
        table = kpi.group(1).strip().splitlines()
        rows = [r.split(" | ") for r in table[2:] if " | " in r]
        stores = [r for r in rows if not r[0].startswith("Totale")]
        total = next((r for r in rows if r[0].startswith("Totale")), None)
        top = stores[0] if stores else None
        if "report mensile" in system.lower():
            md = ["## " + table[0].replace("Mese: ", "Report ")]
            md.append("")
            if total:
                md.append("Il fatturato di catena è %s euro (%s sul mese precedente)." % (total[1], total[2]))
            md += ["", "| Negozio | Fatturato (euro) | Variazione |", "|---|---:|---:|"]
            md += ["| %s | %s | %s |" % (r[0], r[1], r[2]) for r in stores]
            md += ["", "**Da verificare**", "", "- Le variazioni negative rispetto al mese precedente."]
            return {"content": "\n".join(md)}
        change = total[2] if total else "n.d."
        trend = "calo" if change.startswith("-") else "crescita" if change.startswith("+") else "stabile"
        s = "Il fatturato di catena è %s euro, %s sul mese precedente." % (total[1] if total else "n.d.", change)
        if top:
            s += " Il primo negozio è %s con %s euro." % (top[0], top[1])
        return {"content": json.dumps({"sintesi": s, "tendenza": trend,
                                       "daVerificare": ["Le variazioni dei singoli negozi rispetto al mese precedente."]})}

    # --- briefing del giorno (dati tra <briefing> e </briefing>)
    brief = re.search(r"<briefing>(.*?)</briefing>", question, re.S)
    if brief:
        facts = {}
        for line in brief.group(1).splitlines():
            if ": " in line:
                k, v = line.split(": ", 1)
                facts[k.strip()] = v.strip()
        md = ["%s: fatturato di %s euro, %s sulla media degli stessi giorni della settimana e %s sull'anno prima." % (
            facts.get("Giorno", "Ultimo giorno").capitalize(), facts.get("Fatturato del giorno in euro", "n.d."),
            facts.get("Variazione sulla media", "n.d."), facts.get("Variazione sull'anno prima", "n.d.")), ""]
        md.append("- Negozio migliore: %s." % facts.get("Negozio migliore", "n.d."))
        md.append("- Prodotto più venduto: %s." % facts.get("Prodotto più venduto per fatturato", "n.d."))
        urgent = [l for l in brief.group(1).splitlines() if "pezzi in magazzino" in l]
        md.append("- Da riordinare: " + "; ".join(l.replace(" | ", ", ") for l in urgent) + "." if urgent else "- Nessun prodotto da riordinare con urgenza.")
        return {"content": "\n".join(md) + "\n\n*(testo composto dal server di prova, non da un modello)*"}

    # --- anomalie di incasso (tabella tra <anomalie> e </anomalie>)
    anom = re.search(r"<anomalie>(.*?)</anomalie>", question, re.S)
    if anom:
        rows = [r.split(" | ") for r in anom.group(1).splitlines() if " | " in r and not r.startswith("negozio")]
        s = "Nel periodo ci sono giorni in cui l'incasso si discosta dal solito."
        if rows:
            r = rows[0]
            s += " Il caso più forte è %s il %s: %s euro contro %s euro abituali (%s)." % (r[0], r[1], r[3], r[4], r[5])
        s += " Sono segnali statistici da verificare, per esempio chiusure, errori di cassa o promozioni."
        return {"content": s}

    # --- bozza di avviso (argomento tra <argomento> e </argomento>)
    if "bozza di un avviso" in system:
        topic = re.search(r"<argomento>(.*?)</argomento>", question, re.S)
        t = " ".join((topic.group(1) if topic else "").split())
        return {"content": json.dumps({"title": "Avviso per i negozi", "body": t[:380]})}

    # --- chat con strumenti
    results = tool_results(messages)
    if tools and not results and not any(m.get("role") == "tool" for m in messages[-4:]):
        calls = []
        ql = question.lower()
        if "search_company_docs" in tools and any(w in ql for w in ("reso", "rend", "sconto", "sconti", "orari", "orario", "inventario", "trasferiment", "privacy", "cassa", "promozion", "regol", "procedura", "policy")):
            calls.append(tool_call("search_company_docs", {"query": question}))
        if "month_over_month" in tools and any(w in ql for w in ("fattur", "classifica", "negozi", "incass", "vendut")):
            calls.append(tool_call("month_over_month", {"month": month_in(question)}))
        elif "monthly_revenue" in tools and "negozio" in ql:
            calls.append(tool_call("monthly_revenue", {"storeId": "S1", "month": month_in(question)}))
        if "margin_by_category" in tools and "categori" in ql:
            calls.append(tool_call("margin_by_category", {"from": month_in(question) + "-01", "to": month_in(question) + "-28"}))
        if "remember" in tools and "ricorda" in ql:
            calls.append(tool_call("remember", {"key": "preferenza", "value": question[:200]}))
        if calls:
            return {"tool_calls": calls}
        return {"content": "Non ho strumenti adatti a questa domanda."}
    if results:
        parts = []
        data_lines = []
        for r in results:
            for chunk in r.split("\n---\n"):
                m = re.match(r"\[([\w.-]+\.md)\]\n(.*)", chunk, re.S)
                if m:                                    # frammento di documento: riassunto con citazione
                    body = " ".join(m.group(2).split())
                    cut = body[:230].rsplit(" ", 1)[0] + ("…" if len(body) > 230 else "")
                    parts.append("- %s [%s]" % (cut, m.group(1)))
                else:
                    data_lines += [l for l in chunk.splitlines() if l.strip()]
        out = []
        ranked = [re.match(r"(\d+)\. (\w+): ([\d.,]+ €) \((.*)\)$", l) for l in data_lines]
        if data_lines and all(ranked):
            rows = ["| %s | %s | %s | %s |" % m.groups() for m in ranked]
            out.append("**Fatturato per negozio**\n\n| Pos. | Negozio | Fatturato | Variazione |\n|---:|---|---:|---:|\n" + "\n".join(rows))
        elif data_lines:
            out.append("\n".join("- " + l for l in data_lines))
        if parts:
            out.append("**Dai documenti aziendali**\n\n" + "\n".join(parts[:2]))
        return {"content": "\n\n".join(out) + "\n\n*(risposta composta dal server di prova, non da un modello)*"}
    return {"content": "Risposta di prova."}


class Handler(BaseHTTPRequestHandler):
    def log_message(self, fmt, *args):
        sys.stdout.write("[mock-openai] " + (fmt % args) + "\n")
        sys.stdout.flush()

    def _send(self, obj, status=200):
        data = json.dumps(obj).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_POST(self):
        length = int(self.headers.get("Content-Length", "0"))
        body = json.loads(self.rfile.read(length) or b"{}")
        path = self.path.split("?")[0]
        if path.endswith("/embeddings"):
            inputs = body.get("input", [])
            inputs = [inputs] if isinstance(inputs, str) else inputs
            data = [{"object": "embedding", "index": i, "embedding": embed(t if isinstance(t, str) else "")} for i, t in enumerate(inputs)]
            return self._send({"object": "list", "data": data, "model": body.get("model", "mock"),
                               "usage": {"prompt_tokens": 1, "total_tokens": 1}})
        if path.endswith("/chat/completions"):
            # Come i modelli GPT-5.4 e successivi (es. gpt-6-luna): in Chat Completions le funzioni (tools) si possono usare
            # solo con reasoning_effort = "none"; il predefinito del modello è "medium", quindi senza l'impostazione l'errore è 400.
            if body.get("tools") and body.get("reasoning_effort") != "none":
                return self._send({"error": {"message": "Function calling with reasoning_effort other than 'none' is not supported "
                                                         "in Chat Completions for this model. Use the Responses API.",
                                             "type": "invalid_request_error", "param": "reasoning_effort", "code": None}}, 400)
            r = chat(body)
            msg = {"role": "assistant", "content": r.get("content")}
            finish = "stop"
            if r.get("tool_calls"):
                msg["tool_calls"] = r["tool_calls"]
                msg["content"] = None
                finish = "tool_calls"
            return self._send({"id": "chatcmpl-mock", "object": "chat.completion", "created": int(time.time()),
                               "model": body.get("model", "mock"),
                               "choices": [{"index": 0, "message": msg, "finish_reason": finish}],
                               "usage": {"prompt_tokens": 1, "completion_tokens": 1, "total_tokens": 2}})
        self._send({"error": {"message": "percorso non supportato: " + path}}, 404)


if __name__ == "__main__":
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 8089
    ThreadingHTTPServer(("127.0.0.1", port), Handler).serve_forever()
