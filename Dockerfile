FROM eclipse-temurin:21-jdk-alpine AS backend-builder

WORKDIR /workspace/backend

COPY backend/.mvn .mvn
COPY backend/mvnw backend/pom.xml ./

RUN chmod +x mvnw

COPY backend/src src

RUN ./mvnw \
    --batch-mode \
    --no-transfer-progress \
    -DskipTests \
    package


FROM node:20-alpine AS otp-builder

WORKDIR /workspace/otp

COPY universal-email-otp/package.json ./
COPY universal-email-otp/package-lock.json ./

RUN npm ci --omit=dev

COPY universal-email-otp/server.js ./
COPY universal-email-otp/src src


FROM eclipse-temurin:21-jre-alpine

RUN apk add --no-cache nodejs tini

WORKDIR /app

COPY --from=backend-builder \
    /workspace/backend/target/*.jar \
    /app/backend.jar

COPY --from=otp-builder \
    /workspace/otp \
    /app/universal-email-otp

COPY deploy/start.sh /app/start.sh

RUN sed -i 's/\r$//' /app/start.sh \
    && chmod +x /app/start.sh

ENV OTP_INTERNAL_PORT=4000

EXPOSE 10000

ENTRYPOINT ["/sbin/tini", "-s", "--", "/app/start.sh"]