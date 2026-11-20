# Estágio 1: Compilação das fontes Java
FROM eclipse-temurin:21-jdk-alpine AS builder
WORKDIR /app

COPY pom.xml .
COPY lib ./lib
COPY src ./src
COPY simulador_bairro ./simulador_bairro
COPY evals ./evals

RUN mkdir -p target/classes && javac -encoding UTF-8 -cp "lib/*" -d target/classes $(find src simulador_bairro evals -name "*.java")

# Estágio 2: Imagem leve de runtime
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

COPY --from=builder /app/target/classes ./target/classes
COPY --from=builder /app/lib ./lib
COPY --from=builder /app/src/servico_operacional/data ./src/servico_operacional/data
COPY --from=builder /app/src/servico_triagem/data ./src/servico_triagem/data
COPY --from=builder /app/simulador_bairro/cenarios ./simulador_bairro/cenarios
COPY --from=builder /app/evals/cenarios ./evals/cenarios

CMD ["java", "-cp", "target/classes:lib/*", "app.OperacionalApp"]
