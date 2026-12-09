import {createRoot} from 'react-dom/client';
import {registerSW} from 'virtual:pwa-register';
import {initPWAInstallListeners} from './hooks/usePWAInstall.ts';
import App from './App.tsx';
import './index.css';

initPWAInstallListeners();
registerSW({immediate: true});

createRoot(document.getElementById('root')!).render(<App />);
