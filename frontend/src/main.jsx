import React from 'react';
import { createRoot } from 'react-dom/client';
import { HashRouter } from 'react-router-dom';
import '@tabler/core/dist/css/tabler.min.css';
import './styles.css';
import App from './App.jsx';

// HashRouter: gli indirizzi sono /#/voce/5, quindi il server non deve conoscere le rotte dell'interfaccia.
createRoot(document.getElementById('root')).render(
  <React.StrictMode>
    <HashRouter>
      <App />
    </HashRouter>
  </React.StrictMode>,
);
