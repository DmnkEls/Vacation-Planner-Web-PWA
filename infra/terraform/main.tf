# Lokaler kind-Cluster + ArgoCD-Bootstrap (M8/M9).
# Voraussetzungen auf dem Host: terraform, kind, kubectl, helm.
#   terraform init && terraform apply

terraform {
  required_version = ">= 1.7"
  required_providers {
    helm = {
      source  = "hashicorp/helm"
      version = "~> 2.13"
    }
    kubernetes = {
      source  = "hashicorp/kubernetes"
      version = "~> 2.32"
    }
    null = {
      source  = "hashicorp/null"
      version = "~> 3.2"
    }
  }
}

variable "cluster_name" {
  type    = string
  default = "vacation-planner"
}

# --- Cluster via kind-CLI ---
resource "null_resource" "kind_cluster" {
  triggers = { name = var.cluster_name }

  provisioner "local-exec" {
    command = "kind create cluster --name ${var.cluster_name} --config ${path.module}/kind-config.yaml 2>/dev/null || true"
  }

  provisioner "local-exec" {
    when    = destroy
    command = "kind delete cluster --name ${self.triggers.name} 2>/dev/null || true"
  }
}

# Provider-Blöcke kennen kein depends_on; die Reihenfolge ergibt sich über die Ressourcen
# (alle Kubernetes-/Helm-Ressourcen unten hängen von null_resource.kind_cluster ab).
provider "kubernetes" {
  config_path    = "~/.kube/config"
  config_context = "kind-${var.cluster_name}"
}

provider "helm" {
  kubernetes {
    config_path    = "~/.kube/config"
    config_context = "kind-${var.cluster_name}"
  }
}

# --- Namespace ---
resource "kubernetes_namespace" "argocd" {
  metadata { name = "argocd" }
  depends_on = [null_resource.kind_cluster]
}

# --- ArgoCD (GitOps) ---
resource "helm_release" "argocd" {
  name             = "argocd"
  repository       = "https://argoproj.github.io/argo-helm"
  chart            = "argo-cd"
  namespace        = kubernetes_namespace.argocd.metadata[0].name
  create_namespace = false

  set {
    name  = "server.service.type"
    value = "NodePort"
  }

  set {
    name  = "server.service.nodePortHttp"
    value = "30080"
  }
}

output "app_url" {
  value = "http://localhost:8088 (nach dem Sync der ArgoCD-Application, siehe infra/argocd/app.yaml)"
}
