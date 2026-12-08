
# StayHub

StayHub is an Airbnb-style hotel booking application built using Java 21 and Spring Boot 3.4.0.

## Tech Stack

- Java 21
- Spring Boot 3.4.0
- Maven
- PostgreSQL
- Redis
- Stripe
- Docker

## CI/CD Pipeline

StayHub uses GitHub Actions to automate its build, testing, and Docker image publishing process.

The pipeline has two jobs:

1. **Build and Test:** Runs on pushes to the main branch and pull requests. It configures Java 21 and executes `mvn -B verify`.
2. **Publish Docker Image:** After successful tests, publishes the Docker image to GitHub Container Registry (GHCR) when code is pushed to main.

Published image:

`ghcr.io/akhileshg2505/stayhub`

The image is published with a `latest` tag and a commit-specific SHA tag.

## CI Status

[![CI](https://github.com/AkhileshG2505/StayHub/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/AkhileshG2505/StayHub/actions/workflows/ci.yml)

## Run Locally with Docker Compose

### Prerequisites

- Docker Desktop
- Docker Compose

### Configuration

Create a `.env` file in the project root and configure the required variables:

- `DB_PASSWORD`
- `DB_URL`
- `DB_USERNAME`
- `JWT_SECRET_KEY`
- `STRIPE_SECRET_KEY`
- `STRIPE_WEBHOOK_SECRET`
- `FRONTEND_URL`

Use your own credentials. Never commit your `.env` file.

### Start the application

```bash
docker compose up -d --build
```

### Check running containers

```bash
docker compose ps
```

### View application logs

```bash
docker compose logs -f app
```

### Stop the application

```bash
docker compose down
```
