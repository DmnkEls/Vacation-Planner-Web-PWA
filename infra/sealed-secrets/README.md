# Sealed Secrets (M11)

Für lokale Secrets im kind-Cluster. Bitnami Sealed Secrets verschlüsselt Secrets so,
dass sie gefahrlos ins Git dürfen (nur der Controller im Cluster kann sie entschlüsseln).

## Install (einmalig im Cluster)

```bash
helm repo add sealed-secrets https://bitnami-labs.github.io/sealed-secrets
helm install sealed-secrets sealed-secrets/sealed-secrets -n kube-system
```

## Secret versiegeln & committen

```bash
echo -n 'vacation' | kubectl create secret generic db-creds \
  --dry-run=client --from-literal=password=vacation -o yaml > db-creds.yaml
kubeseal --format=yaml < db-creds.yaml > infra/sealed-secrets/db-creds-sealed.yaml
kubectl delete -f db-datasource-secret.yaml 2>/dev/null
git add infra/sealed-secrets/db-creds-sealed.yaml   # sicher im Repo
```

> M11 ist im Lerncluster optional (Dev-Secrets sind Klartext in values.yaml).
> Für Prod-/Staging-Übernahme ist dieser Flow maßgeblich.
