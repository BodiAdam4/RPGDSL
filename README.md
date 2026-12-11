# RPGDSL

Az alkalmazás telepített változata kipróbálható: **[adambodi.hu](https://adambodi.hu)**.

A telepített változat modellbeállításai:

```dotenv
GEMINI_INTENT_MODEL="gemini-3.5-flash-lite"
GEMINI_NARRATION_MODEL="gemini-3.5-flash-lite"
```

Szöveges kalandjátékok leírására, szerkesztésére és futtatására szolgáló alkalmazás, Angular frontenddel és Spring Boot backenddel.

## Előfeltételek

- Java 24
- Node.js és npm
- Gemini-, illetve JEV API-kulcs

## Backend indítása

```bash
cd backend/rpg-backend
export GEMINI_API_KEY="SAJAT_GEMINI_API_KULCS"
./mvnw spring-boot:run
```

A backend alapértelmezett címe **http://localhost:8080**, az API alapútvonala **http://localhost:8080/api**.

## Frontend indítása

```bash
cd frontend/rpg-dsl-ui
npm ci
npm start
```
A böngészőben nyisd meg: **http://localhost:4200**.

## Környezeti változók

| Változó | Alapérték | Jelentés |
|---|---|---|
| `GEMINI_API_KEY` | Nincs | A Gemini eléréséhez szükséges kulcs. Gemini-alapú szándékfelismeréshez és bekapcsolt narrációhoz kell. |
| `JEV_API_KEY` | Nincs | A JEV szándékfelismerő kulcsa; `GAME_INTENT_PROVIDER=jev` esetén szükséges. |
| `GAME_INTENT_PROVIDER` | `gemini` | A szándékfelismerő szolgáltatója: `gemini` vagy `jev`. |
| `GEMINI_INTENT_MODEL` | `gemini-3.5-flash-lite` | A Gemini szándékfelismeréshez használt modellazonosítója. |
| `JEV_INTENT_MODEL` | `jev-1.14.0` | A JEV szándékfelismeréshez használt modellazonosítója. |
| `GAME_INTENT_CONFIDENCE_THRESHOLD` | `0.5` | Az intent elfogadásához szükséges pontszám alsó határa, 0 és 1 között. |
| `GAME_NARRATION_ENABLED` | `true` | Az MI-alapú szövegátfogalmazás kapcsolója. `false` esetén az eredeti motorüzenetek jelennek meg. |
| `GEMINI_NARRATION_MODEL` | `gemini-3.5-flash-lite` | A narrációhoz használt Gemini-modell azonosítója. |

JEV-es szándékfelismeréshez állítsd a `GAME_INTENT_PROVIDER` értékét `jev`-re, és add meg a `JEV_API_KEY` változót.

## Esettanulmány és mérés

Az eredeti mérési rekordok ellenőrzését és az új, saját API-kulcsokkal indítható mérést a [mérési csomag külön README-je](backend/rpg-backend/README.md) ismerteti.
