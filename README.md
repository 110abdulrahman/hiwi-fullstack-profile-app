# Profile App

A minimal full-stack application: a Spring Boot backend serving a small REST API and a static frontend, containerized with Docker, and deployed to a local Kubernetes cluster (`kind`).

## What it does

- `GET /api/profile` returns a JSON object with a name and a motivation sentence.
- A static HTML/JS frontend fetches that endpoint and renders it as a simple page.
- The motivation text is externalized to configuration (not hardcoded), so it can be changed without touching code — first via `application.properties` / an environment variable, later via a Kubernetes ConfigMap.

## Tech stack

- Java 17, Spring Boot 3.3.4, Maven
- Docker (multi-stage build)
- Kubernetes (`kind` for a local cluster), `kubectl`
- Image hosted on GitHub Container Registry: `ghcr.io/110abdulrahman/profile-app:1.1`

## Project structure

```
HiWi-Fullstack-Project/
├── pom.xml
├── Dockerfile
├── .dockerignore
├── kind-config.yaml
├── k8s/
│   ├── configmap.yaml
│   ├── secret.yaml
│   ├── deployment.yaml
│   └── service.yaml
└── src/
    ├── main/java/com/hiwi/profileapp/
    │   ├── ProfileAppApplication.java
    │   ├── ProfileController.java
    │   └── Profile.java
    ├── main/resources/
    │   ├── application.properties
    │   └── static/
    │       ├── index.html
    │       └── script.js
    └── test/java/com/hiwi/profileapp/
        └── ProfileControllerTest.java
```

## Running it locally (no Docker, no Kubernetes)

```bash
mvn spring-boot:run
```
Then open `http://localhost:8080`.

## Running the tests

```bash
mvn test
```
Covers the `/api/profile` endpoint via `@WebMvcTest` + `MockMvc`.

## Running it in Docker

```bash
docker build -t profile-app:latest .
docker run -p 8080:8080 profile-app:latest
```
Open `http://localhost:8080`. The motivation text can be overridden without rebuilding the image:
```bash
docker run -p 8080:8080 -e APP_MOTIVATION="custom text here" profile-app:latest
```

## Pushing the image to a registry

```bash
docker tag profile-app:latest ghcr.io/110abdulrahman/profile-app:1.1
docker push ghcr.io/110abdulrahman/profile-app:1.1
```

## Running it on Kubernetes (local `kind` cluster)

1. Create the cluster (the config maps NodePort 30080 to your host so it's reachable from the browser):
   ```bash
   kind create cluster --name profile-cluster --config kind-config.yaml
   ```
2. Load the image into the cluster (avoids needing registry-pull credentials inside `kind`). Use the **exact** image reference from `k8s/deployment.yaml` — `kind` treats `profile-app:1.1` and `ghcr.io/.../profile-app:1.1` as different images even though they're the same build:
   ```bash
   kind load docker-image ghcr.io/110abdulrahman/profile-app:1.1 --name profile-cluster
   ```
3. Apply the manifests:
   ```bash
   kubectl apply -f k8s/
   ```
4. Check it's running:
   ```bash
   kubectl get pods
   kubectl get services
   ```
5. Open `http://localhost:30080` in a browser, or:
   ```bash
   curl http://localhost:30080/api/profile
   ```

To tear down the cluster: `kind delete cluster --name profile-cluster`.

## Design decisions (and what's deliberately left out)

- **Single Pod replica.** This is a learning/demo project, not a production service — one replica is enough to prove the Deployment/Service/ConfigMap pattern works, and it was verified to self-heal (see below).
- **NodePort, not LoadBalancer/Ingress.** `LoadBalancer` requires infrastructure (a cloud provider or MetalLB) that doesn't exist on a local `kind` cluster; `NodePort` is the correct, simplest option here.
- **No database, no auth, no microservices split.** The task is one small REST endpoint plus a static frontend — adding any of these would be unrelated complexity, not a requirement.
- **`kind load docker-image` instead of a registry pull secret.** For a cluster that only ever runs locally, loading the already-built image directly avoids setting up `imagePullSecrets` for a private ghcr.io package, which only matters once the cluster isn't on the same machine as the image.

## Problems encountered and how they were solved

- **Maven wasn't installed** on the dev machine initially (`mvn: command not found`). Installed via `sudo apt install maven`.
- **`kind` wasn't installed either** — the binary had to be downloaded and placed in `/usr/local/bin` separately from `kubectl`, which was installed first.
- **Private registry image inside `kind`:** the image on `ghcr.io` is private, and `kind`'s nodes have no credentials to pull a private image, which would otherwise cause `ImagePullBackOff`. Solved by using `kind load docker-image ...` to hand the already-built image directly to the cluster's node, skipping the pull entirely — a reasonable shortcut for a cluster that only ever runs locally on the same machine as the image.
- **`NodePort` unreachable from the browser at first:** by default, a `kind` cluster's NodePort is only exposed inside the node's own container network, not on the host. Fixed by adding `extraPortMappings` (host `30080` → node `30080`) to `kind-config.yaml` when creating the cluster, rather than discovering this after deployment.
- **`ImagePullBackOff` after adding the health-probe/Secret update:** `kind load docker-image profile-app:1.1 --name profile-cluster` loaded the image under the plain tag `profile-app:1.1`, but the Deployment requests `ghcr.io/110abdulrahman/profile-app:1.1` — a different name to containerd even though it's the same image. Re-running `kind load` with the full `ghcr.io/...` tag fixed the name, but the Pod that had already failed to pull didn't retry on its own — `kubectl rollout restart deployment/profile-app` was needed to make the Deployment recreate the Pod against the now-correctly-tagged image.

## Optional extras implemented

- **Liveness and readiness probes** — added Spring Boot Actuator (`/actuator/health/liveness`, `/actuator/health/readiness`) and wired both into `deployment.yaml`. Confirmed working: `kubectl describe pod` shows `Ready: True` with both probes configured.
- **A Secret** — `k8s/secret.yaml`, injected via `envFrom.secretRef` exactly like the ConfigMap. This app has no real confidential value, so the Secret holds a clearly-labeled fake placeholder (`APP_DEMO_SECRET`) purely to demonstrate the mechanism — confirmed injected via `kubectl exec ... -- printenv APP_DEMO_SECRET`. A real secret should never be committed to git in plaintext the way this demo one is; it would be created directly in the cluster instead.
- **Ingress was intentionally skipped** — it would require installing and running a full Ingress controller inside the `kind` cluster, which is a disproportionate amount of new infrastructure for a single NodePort-exposed service. The assignment itself prefers "a simple, clean solution" over extras added just to check a box.

## Verified end-to-end

- Backend serves correct JSON from `/api/profile` (manually and via `MockMvc` test).
- Frontend renders the fetched data as a page, not raw JSON.
- Docker image builds via a multi-stage `Dockerfile` (build stage discarded, runtime image only ships the jar).
- Image pushed to and pulled from `ghcr.io`.
- Deployed to a local Kubernetes cluster; `kubectl get pods`/`services` show `1/1 Running` and a correctly mapped `NodePort`.
- **Self-healing confirmed directly:** manually deleting the running Pod (`kubectl delete pod ...`) caused the Deployment to automatically create a replacement Pod within seconds, and the Service kept routing traffic to it without any manual reconfiguration — confirmed via a follow-up `curl` returning the same response.
