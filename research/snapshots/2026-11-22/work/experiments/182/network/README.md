# Native network investigation feasibility, cycle 182

No live traffic was captured. The question and qualitative expectations were saved in contract-v1.json before any capture decoding. Source: official Wireshark SampleCaptures description of ipv4frags.pcap (ICMP echo, fragmentation, one-side MTU=1000). Exact packet counts were not an independent predeclared oracle.

run.py executes tshark from a pinned Nix store path, emits a summary, protocol hierarchy, selected frame indices and an exported fragments.pcap. It independently decodes Ethernet/IPv4 headers using Python stdlib and compares selected indices and raw packet bytes. It does not verify every protocol field, real MTU configuration, root cause, application failure or human usefulness.

Replay: python run.py (requires the recorded tshark store path); alternatively acquire the recorded Wireshark version in an isolated Nix environment and adapt exe. No installation into a user/system profile was performed. Nix cached packages remain in the shared store; no garbage collection or unrelated cleanup was attempted. No container, background process or capture interface remains. Retained files are research evidence only; attachment-specific redistribution license is unknown.
