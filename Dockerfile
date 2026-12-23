# Runs the API test suite only. compose.yaml starts the API and its database.
#
#   API_BASE_URL    address of the API as seen from this container. localhost here means the container
#                   itself, so use a service name such as http://api:8080 on a shared Docker network
#   API_COMMIT_SHA  required: commit of the API being tested, shown in the report
FROM maven:3.9.16-eclipse-temurin-21
WORKDIR /suite
ENV MAVEN_CMD=mvn
# Maven Central sometimes answers "429 Too Many Requests" to shared machines such as GitHub's.
# Retry for up to three minutes, instead of Maven's usual 30 seconds.
ENV MAVEN_ARGS=-Daether.connector.http.retryHandler.count=8

# Allure Report runs on Node.js, which needs this library. The Maven image does not include it.
RUN apt-get update \
 && apt-get install --yes --no-install-recommends libatomic1 \
 && rm -rf /var/lib/apt/lists/*

# Dependencies and the Allure runtime are their own layer, downloaded again only when these files change.
# Maven downloads what it needs to run tests only when it runs one, so a throwaway test runs here.
# Without it, every test run would depend on Maven Central being available.
COPY pom.xml allurerc.json ./
RUN mkdir -p src/test/java \
 && echo 'class WarmUpTest { @org.junit.jupiter.api.Test void run() {} }' > src/test/java/WarmUpTest.java \
 && mvn --batch-mode --no-transfer-progress test allure:install \
 && rm -r src target allure-results

COPY scripts ./scripts
COPY src ./src
# Fail the build, not the test run, if the tests do not compile.
RUN mvn --batch-mode --no-transfer-progress test-compile

ENTRYPOINT ["bash", "scripts/run-tests.sh"]
