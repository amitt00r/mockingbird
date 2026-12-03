FROM node:22-alpine AS build
WORKDIR /src
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
# The official AWS/Azure/Google Cloud whiteboard icons aren't in the repository (licensed for diagrams, not
# redistribution): fetch them from the vendors unless already imported locally. Never fails the build; without them
# only the cloud tabs are empty. --build-arg SKIP_CLOUD_ICONS=1 skips it.
ARG SKIP_CLOUD_ICONS=
RUN if [ -z "$SKIP_CLOUD_ICONS" ]; then \
      apk add --no-cache python3 >/dev/null \
      && python3 -I scripts/import-cloud-icons.py --download --if-missing \
      || echo "Could not download the cloud icons; the whiteboard's cloud tabs stay empty."; \
    fi
RUN npm run build

FROM nginx:1.27-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /src/dist /usr/share/nginx/html
