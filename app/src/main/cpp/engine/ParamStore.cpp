#include "ParamStore.h"

#include <algorithm>
#include <cctype>
#include <cmath>
#include <cstdlib>
#include <iomanip>
#include <sstream>

namespace saturn {

namespace {
constexpr std::array<ParamMeta, ParamStore::kCount> kMetaTable = {{
#define SATURN_META(name, key, def, minv, maxv) {ParamId::name, key, def, minv, maxv},
    SATURN_PARAM_LIST(SATURN_META)
#undef SATURN_META
}};
}  // namespace

ParamStore::ParamStore() {
    resetToDefaults();
}

void ParamStore::resetToDefaults() {
    for (int i = 0; i < kCount; ++i) {
        mValues[static_cast<size_t>(i)].store(kMetaTable[static_cast<size_t>(i)].defaultVal,
                                              std::memory_order_relaxed);
    }
}

void ParamStore::set(ParamId id, float value) {
    setByIndex(static_cast<int>(id), value);
}

void ParamStore::setByIndex(int index, float value) {
    if (index < 0 || index >= kCount || !std::isfinite(value)) return;
    const auto& m = kMetaTable[static_cast<size_t>(index)];
    mValues[static_cast<size_t>(index)].store(std::clamp(value, m.minVal, m.maxVal),
                                              std::memory_order_relaxed);
}

float ParamStore::get(ParamId id) const {
    return getByIndex(static_cast<int>(id));
}

float ParamStore::getByIndex(int index) const {
    if (index < 0 || index >= kCount) return 0.0f;
    return mValues[static_cast<size_t>(index)].load(std::memory_order_relaxed);
}

const ParamMeta& ParamStore::meta(ParamId id) {
    return metaByIndex(static_cast<int>(id));
}

const ParamMeta& ParamStore::metaByIndex(int index) {
    if (index < 0 || index >= kCount) return kMetaTable[0];
    return kMetaTable[static_cast<size_t>(index)];
}

int ParamStore::findByKey(const std::string& key) {
    for (int i = 0; i < kCount; ++i) {
        if (key == kMetaTable[static_cast<size_t>(i)].key) return i;
    }
    return -1;
}

std::string ParamStore::exportJson() const {
    std::ostringstream oss;
    oss << std::fixed << std::setprecision(4);
    oss << "{\"version\":1,\"params\":{";
    for (int i = 0; i < kCount; ++i) {
        if (i > 0) oss << ",";
        oss << "\"" << kMetaTable[static_cast<size_t>(i)].key << "\":" << getByIndex(i);
    }
    oss << "}}";
    return oss.str();
}

bool ParamStore::importJson(const std::string& json) {
    // Lightweight, dependency-free parser for flat {"params": {"key": num, ...}}
    const size_t paramsPos = json.find("\"params\"");
    if (paramsPos == std::string::npos) return false;
    const size_t openBrace = json.find('{', paramsPos);
    const size_t closeBrace = json.find('}', openBrace == std::string::npos ? 0 : openBrace);
    if (openBrace == std::string::npos || closeBrace == std::string::npos || closeBrace <= openBrace) {
        return false;
    }

    int applied = 0;
    size_t pos = openBrace + 1;
    while (pos < closeBrace) {
        const size_t q1 = json.find('"', pos);
        if (q1 == std::string::npos || q1 >= closeBrace) break;
        const size_t q2 = json.find('"', q1 + 1);
        if (q2 == std::string::npos || q2 >= closeBrace) break;
        const std::string key = json.substr(q1 + 1, q2 - q1 - 1);

        const size_t colon = json.find(':', q2 + 1);
        if (colon == std::string::npos || colon >= closeBrace) break;
        size_t valStart = colon + 1;
        while (valStart < closeBrace && std::isspace(static_cast<unsigned char>(json[valStart]))) {
            ++valStart;
        }
        char* endPtr = nullptr;
        const double val = std::strtod(json.c_str() + valStart, &endPtr);
        if (endPtr && endPtr > json.c_str() + valStart && std::isfinite(val)) {
            const int idx = findByKey(key);
            if (idx >= 0) {
                setByIndex(idx, static_cast<float>(val));
                ++applied;
            }
            pos = static_cast<size_t>(endPtr - json.c_str());
        } else {
            pos = valStart + 1;
        }
    }
    return applied > 0;
}

}  // namespace saturn
