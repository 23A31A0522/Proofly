# Proofly as a single deployable service.
#
# The React build is copied into the Spring Boot jar's static resources, so
# one process serves both the API and the interface on one origin. That is
# what removes the need for any CORS configuration: the browser never sees a
# second host. It also means one thing to deploy and one URL to hand out.
#
# Build from the repository root, not from backend/:
#   docker build -t proofly .

# ---------- 1. the frontend ----------
FROM node:20-alpine AS frontend
WORKDIR /app

# package files first, so a source-only change does not reinstall node_modules
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci

COPY frontend/ ./
RUN npm run build


# ---------- 2. the jar, with the frontend inside it ----------
FROM maven:3.9-eclipse-temurin-21 AS backend
WORKDIR /app

COPY backend/pom.xml ./
RUN mvn -B -q dependency:go-offline

COPY backend/src ./src
COPY --from=frontend /app/dist ./src/main/resources/static

# Tests run on H2 and need no database, but they are run in CI rather than in
# the image build: a deploy should not be the first place a failure is found.
RUN mvn -B -q clean package -DskipTests


# ---------- 3. what actually runs ----------
FROM eclipse-temurin:21-jre
WORKDIR /app

COPY --from=backend /app/target/*.jar app.jar

# Uploaded documents live on the filesystem, never in MySQL. On a host with
# no persistent volume this directory is empty again after every restart,
# and the version rows will point at files that are gone. Mount a volume
# here if the platform offers one.
ENV PROOFLY_STORAGE_ROOT=/data/documents
RUN mkdir -p /data/documents

# Behind a proxy, every audit row would otherwise record the proxy's address
# instead of the caller's.
ENV SERVER_FORWARD_HEADERS_STRATEGY=framework

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
