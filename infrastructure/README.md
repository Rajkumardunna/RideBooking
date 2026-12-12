# Infrastructure (AWS-ready)

Simple English. Nothing here is deployed yet.

## Planned AWS setup (production)

| Need | AWS service |
|---|---|
| Backend containers | ECS Fargate (2+ tasks) behind an Application Load Balancer (HTTPS with ACM certificate) |
| Database | RDS PostgreSQL (Multi-AZ, automatic backups, point-in-time recovery) |
| Cache / rate limits / live locations | ElastiCache Redis |
| Driver documents | S3 bucket (private, encrypted), backend gives short-lived links |
| Web dashboards | S3 + CloudFront |
| Secrets | AWS Secrets Manager (JWT key, DB password, gateway keys) |
| Logs and alerts | CloudWatch |

Separate AWS accounts or at least separate VPCs/databases for **testing** and **production**.
Testing data must never be copied to production.

## Files

- `Dockerfile.backend` – production image of the backend.
- `docker-compose.testing.yml` – runs backend + PostgreSQL + Redis on one machine for testing (needs Docker).
