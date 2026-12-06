# TP5 — Circuit Breaker avec Resilience4j

## Modifications effectuées

### 1. Dépendance ajoutée dans `booking-service/pom.xml`
```xml
<dependency>
    <groupId>org.springframework.cloud</groupId>
    <artifactId>spring-cloud-starter-circuitbreaker-resilience4j</artifactId>
</dependency>
```

### 2. Configuration dans `config-repo/booking-service.yml`
- Activation du circuit breaker OpenFeign
- Configuration des seuils Resilience4j :
  - Fenêtre glissante : 10 appels
  - Minimum d'appels : 5
  - Seuil d'échec : 50%
  - Délai en état ouvert : 10s
  - Appels permis en half-open : 3
  - Time limit : 4s
- Timeouts configurés : connect=2s, read=3s

### 3. Classes Java créées

**GlobalExceptionHandler** : Mappe les exceptions en codes HTTP
- `FeignException.NotFound` → 404
- `RetryableException` et `CallNotPermittedException` → 503

**Resilience4jConfig** : Configure le circuit breaker
- Ignore les erreurs 404 et 400 (ne comptent pas comme échecs)
- Configure tous les seuils depuis les properties

**EventServiceResilienceProperties** : Charge la config depuis YAML

## Tests — Exercice 5

### Prérequis
Lancer tous les services :
```powershell
# Terminal 1 - Config Server
$env:CONFIG_REPO_LOCATION = 'file:/' + ((Resolve-Path .\config-repo).Path -replace '\\', '/')
.\mvnw.cmd -pl services/config-server spring-boot:run

# Terminal 2 - Discovery Service
.\mvnw.cmd -pl services/discovery-service spring-boot:run

# Terminal 3 - Event Service
.\mvnw.cmd -pl services/event-service spring-boot:run

# Terminal 4 - Booking Service
.\mvnw.cmd -pl services/booking-service spring-boot:run

# Terminal 5 - API Gateway (optionnel)
.\mvnw.cmd -pl services/api-gateway spring-boot:run
```

### Test 1 : Les 404 n'ouvrent pas le circuit

Avec Event-Service **actif** :

```powershell
# Tester 4 fois avec un événement inexistant (999)
# Réponse attendue : 404 à chaque fois
curl -X GET http://localhost:8083/api/bookings/test-event/999
curl -X GET http://localhost:8083/api/bookings/test-event/999
curl -X GET http://localhost:8083/api/bookings/test-event/999
curl -X GET http://localhost:8083/api/bookings/test-event/999

# Tester avec un événement existant (1)
# Réponse attendue : 200 avec les détails de l'événement
curl -X GET http://localhost:8083/api/bookings/test-event/1
```

✅ **Résultat attendu** : Les 404 ne comptent pas comme échecs, le circuit reste CLOSED.

### Test 2 : Ouverture du circuit quand Event-Service tombe

**Arrêter Event-Service** (Ctrl+C dans son terminal)

Depuis Booking-Service toujours actif, envoyer 10 requêtes :

```powershell
# PowerShell
$RESERVATION_URL = "http://localhost:8083/api/bookings/test-event/1"

for ($i = 1; $i -le 10; $i++) {
    Write-Host "Réservation $("{0:D2}" -f $i) — " -NoNewline
    $response = Invoke-WebRequest -Uri $RESERVATION_URL -Method GET -ErrorAction SilentlyContinue
    if ($response) {
        Write-Host "HTTP $($response.StatusCode) — $($response.Headers.'X-Response-Time')"
    } else {
        Write-Host "HTTP 503 — Service Unavailable"
    }
}
```

**Résultats attendus :**

| Appels | État circuit | Résultat |
|--------|-------------|----------|
| 1-3 | CLOSED | HTTP 503 (échec distant, temps long ~2-3s) |
| 4 | CLOSED → OPEN | HTTP 503 (4e échec, 4/4 = 100% > 50%, circuit s'ouvre) |
| 5-10 | OPEN | HTTP 503 (rejet rapide, temps court <1s, sans appel réseau) |

✅ **Le 5e appel est le premier rejeté immédiatement sans appeler Event-Service**

### Test 3 : Half-Open après 10s

Attendre 10 secondes après le dernier appel, puis renvoyer 3 requêtes :

```powershell
Start-Sleep -Seconds 10

# 3 appels de test en half-open
for ($i = 1; $i -le 3; $i++) {
    Write-Host "Test Half-Open $i — " -NoNewline
    curl -X GET http://localhost:8083/api/bookings/test-event/1
}
```

**Si Event-Service est toujours arrêté** : Les 3 appels échouent → circuit se rouvre

**Si Event-Service est redémarré** : Les 3 appels réussissent → circuit se referme

## Vérification

✅ **Circuit CLOSED** : Les appels passent normalement
✅ **Les 404 sont ignorés** : Ne comptent pas dans le taux d'échec
✅ **Circuit OPEN après 4 échecs** (4/5 = 80% > 50%)
✅ **Rejets rapides** : Appels 5-10 ne tentent pas Event-Service
✅ **HTTP 503** pour indisponibilité (pas de fausse réservation)
✅ **Half-Open après 10s** : 3 appels de test

## Notes importantes

- **Connection refused** échoue déjà rapidement : le gain du breaker apparaît surtout avec des timeouts lents
- Le circuit protège Booking-Service en évitant d'attendre inutilement
- Les erreurs métier (404) ne sont jamais considérées comme des pannes système
