# Frontend

React 19 + TypeScript + Vite. `react-router-dom` is the only runtime
dependency beyond React — no CSS framework and no component library.

```powershell
npm install
npm run dev     # Vite on 5173, proxying /api to the backend on 8080
npm run build   # tsc -b && vite build -- the typecheck is part of the build
npm run lint    # oxlint
```

The backend must be running for anything past the login screen.

`src/styles/index.css` is the entire stylesheet and the single source of
styling; the design rules it follows are in
[../docs/ARCHITECTURE.md](../docs/ARCHITECTURE.md).
