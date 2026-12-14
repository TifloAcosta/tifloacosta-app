#import <Foundation/Foundation.h>
NS_ASSUME_NONNULL_BEGIN
@interface ReaderNeuralLocalG2P : NSObject
- (nullable instancetype)initWithRoot:(NSURL *)root error:(NSError **)error NS_SWIFT_NAME(init(root:));
- (nullable NSString *)phonemesForWord:(NSString *)word error:(NSError **)error NS_SWIFT_NAME(phonemes(for:));
- (nullable NSString *)phonemesForWord:(NSString *)word language:(NSString *)language error:(NSError **)error NS_SWIFT_NAME(phonemes(for:language:));
@end

// Serial owner of the pinned Kitten Pico ES waveform session.
@interface ReaderNeuralKittenONNX : NSObject
- (nullable instancetype)initWithModel:(NSURL *)model error:(NSError **)error NS_SWIFT_NAME(init(model:));
- (nullable NSData *)waveformWithIDs:(NSData *)ids style:(NSData *)style
                              error:(NSError **)error NS_SWIFT_NAME(waveform(ids:style:));
@end
NS_ASSUME_NONNULL_END
