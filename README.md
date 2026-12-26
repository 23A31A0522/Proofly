# Proofly
**Intelligent Document Version Control & Approval System**

This repository is organized as a separate Spring Boot backend and React frontend.

## Project layout
- `backend/` — Java Spring Boot REST API (Maven project will be generated here)
- `frontend/` — React + Vite application (initialize this after backend setup)
- `storage/documents/` — local development storage for uploaded files; do not commit uploads
- `docs/` — API, database and project documentation

## Planned stack
- Java 21 LTS, Spring Boot, Maven Wrapper
- Spring Data JPA / Hibernate, MySQL
- Spring Security + JWT
- React + Vite
- Postman for API testing

## Important
This ZIP creates the folder structure only. It does **not** pretend the backend or frontend is already runnable. We will generate the Spring Boot and Vite applications inside their folders in the next setup steps.
