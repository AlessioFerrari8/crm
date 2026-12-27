# syntax=docker/dockerfile:1

# Build del bundle browser (l'app e' una SPA Angular, niente SSR) e poi serve gli statici con
# nginx. .npmrc nel context porta legacy-peer-deps=true (lucide-angular non ha ancora il peerDep
# per Angular 22), cosi' npm ci non fallisce con ERESOLVE.
# Versione e digest fissati: come si aggiornano e' scritto in docker/compose.yml.
FROM node:22.24.0-alpine3.25@sha256:83d923b3c7447fd998cbada9d918d67f64efc7375a104f4ce681f0e8cd496400 AS build
WORKDIR /app

COPY package.json package-lock.json .npmrc ./
RUN npm ci

COPY . .
RUN npm run build

FROM nginx:1.30.9-alpine@sha256:83cc137be6094da4a311e2882a048eb15d463ff06250f4c05dd611d27468bdce AS runtime
COPY --from=build /app/dist/frontend/browser /usr/share/nginx/html
COPY nginx.conf /etc/nginx/conf.d/default.conf

# senza root: il pid e i file temporanei vanno dove l'utente nginx puo' scrivere. La porta resta la 80, dentro un
# container Docker la puo' aprire chiunque
RUN sed -i -e '/^user /d' -e 's#^pid .*#pid /tmp/nginx.pid;#' /etc/nginx/nginx.conf \
    && chown -R nginx:nginx /var/cache/nginx
USER nginx

EXPOSE 80
CMD ["nginx", "-g", "daemon off;"]
