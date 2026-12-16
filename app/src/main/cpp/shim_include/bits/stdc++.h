// Android (libc++) has no <bits/stdc++.h>. The quantum-knight submodule is
// used exactly as-is, so this shim header supplies the standard headers its
// single TU expects. Lives outside the submodule; submodule stays untouched.
#pragma once
#include <algorithm>
#include <array>
#include <cctype>
#include <chrono>
#include <climits>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <fstream>
#include <iomanip>
#include <iostream>
#include <limits>
#include <map>
#include <random>
#include <set>
#include <sstream>
#include <string>
#include <utility>
#include <vector>
