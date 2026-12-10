#import <Foundation/Foundation.h>
NS_ASSUME_NONNULL_BEGIN
@interface ReaderNeuralLocalG2P : NSObject
- (nullable instancetype)initWithRoot:(NSURL *)root error:(NSError **)error NS_SWIFT_NAME(init(root:));
- (nullable NSString *)phonemesForWord:(NSString *)word error:(NSError **)error NS_SWIFT_NAME(phonemes(for:));
@end
NS_ASSUME_NONNULL_END
