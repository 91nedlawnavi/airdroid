// Offline check against Curtion/esp32-airdrop v0.0.6 main/frame.cpp and main/send_wire.cpp.
#include "upstream/frame.hpp"
#include "upstream/send_wire.hpp"
#include <algorithm>
#include <cassert>
#include <iostream>
#include <vector>
#include <string_view>

uint64_t number(std::span<const uint8_t> field) {
    uint64_t value = 0;
    for (size_t i = 0; i < field.size(); ++i) {
        value |= uint64_t{field[i]} << (i * 8);
    }
    return value;
}

int main() {
    using namespace bridge;
    FrameDecoder decoder;
    Frame frame{};
    std::array<uint8_t, 64> block{};
    std::optional<send_wire::Start> start;
    std::vector<uint8_t> data;
    int count = 0;
    while (std::cin) {
        std::cin.read(reinterpret_cast<char*>(block.data()), block.size());
        std::span<const uint8_t> input(block.data(), std::cin.gcount());
        for (;;) {
            auto result = decoder.next(input, frame);
            if (result == DecodeResult::need_input) break;
            if (result == DecodeResult::invalid) return 2;
            ++count;
            auto bytes = frame.payload;
            assert(frame.id == static_cast<unsigned>(std::min(count, 3)));
            if (count <= 2) {
                assert(frame.type == Type::hello && bytes.size() == 4);
                assert(number(bytes) == (count == 1 ? 0x02 : 0x020102));
            } else if (count == 3) {
                assert(frame.type == Type::send_start);
                start = send_wire::decode_start(bytes);
                assert(start && start->file_size == 8193 && start->port == 8770);
                assert(std::string_view(start->filename.data()) == "café.txt");
            } else if (count < 7) {
                assert(frame.type == Type::send_data && bytes.size() == (count == 6 ? 1 : 4096));
                data.insert(data.end(), bytes.begin(), bytes.end());
            } else {
                assert(frame.type == Type::send_end && bytes.size() == 12);
                assert(number(bytes.first(8)) == data.size() && data.size() == start->file_size);
                assert(number(bytes.last(4)) == crc32(0, data));
                for (size_t i = 0; i < data.size(); ++i) {
                    assert(data[i] == 'A' + i % 26);
                }
            }
        }
    }
    assert(start && count == 7);
    std::array<uint8_t, 4096> plist{};
    auto len = send_wire::ask(*start, "AirDroid", "020000000002",
                              "00000000-0000-4000-8000-000000000000", plist);
    assert(len > 0);
    std::cout.write(reinterpret_cast<char*>(plist.data()), len);
}
