# The brokers and the database VM have no public IP: the project allows only 4 in-use
# external IPs per region. They reach Docker Hub, apt and Google APIs through this NAT,
# which uses a single external IP. Inbound traffic is unchanged: sensors use the MQTT
# load balancer, the backend uses internal IPs and SSH goes through IAP.

resource "google_compute_router" "main" {
  name    = "${local.name}-router"
  network = "default"
  region  = var.region
}

resource "google_compute_router_nat" "main" {
  name                               = "${local.name}-nat"
  router                             = google_compute_router.main.name
  region                             = var.region
  nat_ip_allocate_option             = "AUTO_ONLY"
  source_subnetwork_ip_ranges_to_nat = "ALL_SUBNETWORKS_ALL_IP_RANGES"

  log_config {
    enable = true
    filter = "ERRORS_ONLY"
  }
}
