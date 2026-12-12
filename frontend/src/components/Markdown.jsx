import ReactMarkdown from 'react-markdown';
import remarkGfm from 'remark-gfm';

// Seconda difesa dopo il filtro del server: HTML ignorato, immagini rimosse, link mostrati come testo semplice.
// Una risposta del modello non può quindi caricare niente dall'esterno né portare l'utente fuori dall'applicazione.
const components = {
  a: ({ children }) => <span>{children}</span>,
  img: () => null,
  table: ({ children }) => <table className="table table-sm table-bordered">{children}</table>,
};

export default function Markdown({ text }) {
  return (
    <div className="md">
      <ReactMarkdown remarkPlugins={[remarkGfm]} skipHtml components={components} urlTransform={() => ''}>
        {text}
      </ReactMarkdown>
    </div>
  );
}
